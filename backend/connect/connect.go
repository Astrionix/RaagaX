package connect

import (
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/hex"
	"fmt"
	"log"
	"math/big"
	"net"
	"net/http"
	"strings"
	"sync"
	"time"
	"unicode"

	"github.com/gorilla/websocket"

	"raaga/backend/clock"
	"raaga/backend/config"
	"raaga/backend/hub"
)

const (
	CodeTTL          = 3 * time.Minute
	PairSessionTTL   = 2 * time.Minute
	MaxWatchPeers    = 64
	MaxTokenEntries  = 100000
	registerTimeout  = 10 * time.Second
	codeDigits       = 6
)

// PeerMeta describes an online Raaga Connect device.
type PeerMeta struct {
	ID       string `json:"id"`
	Name     string `json:"name"`
	Platform string `json:"platform"`
	Form     string `json:"form"`
	App      string `json:"app,omitempty"`
}

type deviceRecord struct {
	meta       PeerMeta
	watch      map[string]struct{}
	conn       *hub.SafeConn
	ip         string
	lastSeenMs int64
}

type pairCodeEntry struct {
	code        string
	ownerID     string
	ownerConn   *hub.SafeConn
	expiresAtMs int64
}

type pairSession struct {
	id          string
	ownerID     string
	claimantID  string
	expiresAtMs int64
}

type codeBucket struct {
	windowStart time.Time
	count       int
}

type outgoing struct {
	conn    *hub.SafeConn
	payload interface{}
}

type inboundFrame struct {
	Type     string   `json:"t"`
	DeviceID string   `json:"deviceId,omitempty"`
	Secret   string   `json:"secret,omitempty"`
	Name     string   `json:"name,omitempty"`
	Platform string   `json:"platform,omitempty"`
	Form     string   `json:"form,omitempty"`
	App      string   `json:"app,omitempty"`
	Watch    []string `json:"watch,omitempty"`
	Peers    []string `json:"peers,omitempty"`
	Code     string   `json:"code,omitempty"`
	To       string   `json:"to,omitempty"`
	PairID   string   `json:"pairId,omitempty"`
	Kind     string   `json:"kind,omitempty"`
	Data     string   `json:"data,omitempty"`
	At       int64    `json:"at,omitempty"`
}

// Relay coordinates Cloud E2EE Raaga Connect WebSockets (/ws/connect):
// mutual presence for paired devices, 6-digit single-use pairing codes,
// and blind forwarding of handshake and AES-GCM frames.
type Relay struct {
	mu           sync.RWMutex
	devices      map[string]*deviceRecord
	tokenHashes  map[string][32]byte
	tokenOrder   []string
	codes        map[string]*pairCodeEntry
	pairSessions map[string]*pairSession
	codeLimits   map[string]codeBucket
	claimLimits  map[string]codeBucket
	upgrader     websocket.Upgrader
	now          func() int64
	RemoteIP     func(*http.Request) string
}

func NewRelay() *Relay {
	return &Relay{
		devices:      make(map[string]*deviceRecord),
		tokenHashes:  make(map[string][32]byte),
		codes:        make(map[string]*pairCodeEntry),
		pairSessions: make(map[string]*pairSession),
		codeLimits:   make(map[string]codeBucket),
		claimLimits:  make(map[string]codeBucket),
		upgrader: websocket.Upgrader{
			CheckOrigin: func(r *http.Request) bool {
				origin := r.Header.Get("Origin")
				return origin == "" || config.IsAllowedOrigin(origin)
			},
		},
		now: clock.NowMs,
	}
}

func (rl *Relay) requestIP(r *http.Request) string {
	if rl.RemoteIP != nil {
		if ip := strings.TrimSpace(rl.RemoteIP(r)); ip != "" {
			return ip
		}
	}
	host, _, err := net.SplitHostPort(r.RemoteAddr)
	if err == nil && host != "" {
		return host
	}
	return strings.TrimSpace(r.RemoteAddr)
}

func (rl *Relay) ServeWS(w http.ResponseWriter, r *http.Request) {
	conn, err := rl.upgrader.Upgrade(w, r, nil)
	if err != nil {
		log.Printf("Connect WebSocket upgrade failed: %v", err)
		return
	}

	limit := config.ConnectWebSocketMaxBytes
	if limit < 64*1024 {
		limit = 512 * 1024
	}
	conn.SetReadLimit(limit)
	_ = conn.SetReadDeadline(time.Now().Add(registerTimeout))

	var reg inboundFrame
	if err := conn.ReadJSON(&reg); err != nil || reg.Type != "register" {
		_ = conn.Close()
		return
	}

	meta, secretHash, watchSet, errMsg := validateRegister(&reg)
	if errMsg != "" {
		sc := hub.NewSafeConn(conn)
		_ = sc.SendAndClose(map[string]interface{}{
			"t":       "error",
			"code":    "bad_register",
			"message": errMsg,
		})
		return
	}

	idleTimeout := time.Duration(config.ConnectionIdleMs) * time.Millisecond
	if idleTimeout < time.Minute {
		idleTimeout = 15 * time.Minute
	}
	_ = conn.SetReadDeadline(time.Now().Add(idleTimeout))
	conn.SetPongHandler(func(string) error {
		return conn.SetReadDeadline(time.Now().Add(idleTimeout))
	})

	peerIP := rl.requestIP(r)
	sc := hub.NewSafeConn(conn)
	prevConn, registeredPayload, notify := rl.attachDevice(meta, secretHash, watchSet, sc, peerIP)
	if registeredPayload == nil {
		_ = sc.SendAndClose(map[string]interface{}{
			"t":       "error",
			"code":    "unauthorized",
			"message": "device credentials mismatch",
		})
		return
	}

	if prevConn != nil && prevConn != sc {
		_ = prevConn.CloseGoingAway("replaced by newer connection")
	}

	_ = sc.WriteJSON(registeredPayload)
	sendAll(notify)

	defer func() {
		_ = sc.Close()
		offlineNotify := rl.detachDevice(meta.ID, sc)
		sendAll(offlineNotify)
	}()

	for {
		var frame inboundFrame
		if err := conn.ReadJSON(&frame); err != nil {
			return
		}
		_ = conn.SetReadDeadline(time.Now().Add(idleTimeout))
		rl.handleFrame(meta.ID, sc, &frame)
	}
}

func validateRegister(f *inboundFrame) (PeerMeta, [32]byte, map[string]struct{}, string) {
	var zero [32]byte
	id := strings.TrimSpace(f.DeviceID)
	if !validDeviceID(id) {
		return PeerMeta{}, zero, nil, "invalid deviceId"
	}
	secret := strings.TrimSpace(f.Secret)
	if len(secret) < 16 || len(secret) > 256 {
		return PeerMeta{}, zero, nil, "invalid device secret"
	}
	name := strings.TrimSpace(f.Name)
	if name == "" {
		name = "Raaga Device"
	}
	if len(name) > 80 {
		name = name[:80]
	}
	platform := normalizeToken(f.Platform, "unknown")
	form := normalizeToken(f.Form, "desktop")
	app := strings.TrimSpace(f.App)
	if len(app) > 32 {
		app = app[:32]
	}
	watch := sanitizeWatch(f.Watch, id)
	return PeerMeta{
		ID:       id,
		Name:     name,
		Platform: platform,
		Form:     form,
		App:      app,
	}, sha256.Sum256([]byte(secret)), watch, ""
}

func (rl *Relay) attachDevice(
	meta PeerMeta,
	secretHash [32]byte,
	watchSet map[string]struct{},
	sc *hub.SafeConn,
	peerIP string,
) (prev *hub.SafeConn, registered map[string]interface{}, notify []outgoing) {
	now := rl.now()
	rl.mu.Lock()
	defer rl.mu.Unlock()

	if existingHash, ok := rl.tokenHashes[meta.ID]; ok {
		if subtle.ConstantTimeCompare(existingHash[:], secretHash[:]) != 1 {
			return nil, nil, nil
		}
	} else {
		if len(rl.tokenHashes) >= MaxTokenEntries && len(rl.tokenOrder) > 0 {
			evict := rl.tokenOrder[0]
			rl.tokenOrder = rl.tokenOrder[1:]
			if rec, online := rl.devices[evict]; !online || rec.conn == nil {
				delete(rl.tokenHashes, evict)
			}
		}
		rl.tokenHashes[meta.ID] = secretHash
		rl.tokenOrder = append(rl.tokenOrder, meta.ID)
	}

	var prevMeta PeerMeta
	var hadConn bool
	if existing, ok := rl.devices[meta.ID]; ok {
		prev = existing.conn
		prevMeta = existing.meta
		hadConn = existing.conn != nil
	}

	rec := &deviceRecord{
		meta:       meta,
		watch:      watchSet,
		conn:       sc,
		ip:         peerIP,
		lastSeenMs: now,
	}
	rl.devices[meta.ID] = rec

	onlinePeers := make([]PeerMeta, 0)
	for otherID := range watchSet {
		other, ok := rl.devices[otherID]
		if !ok || other.conn == nil {
			continue
		}
		if _, mutual := other.watch[meta.ID]; !mutual {
			continue
		}
		onlinePeers = append(onlinePeers, other.meta)
		if !hadConn || prevMeta != meta {
			notify = append(notify, outgoing{
				conn: other.conn,
				payload: map[string]interface{}{
					"t":    "peerOnline",
					"peer": meta,
				},
			})
		}
	}

	return prev, map[string]interface{}{
		"t":           "registered",
		"deviceId":    meta.ID,
		"onlinePeers": onlinePeers,
		"serverMs":    now,
	}, notify
}

func (rl *Relay) detachDevice(deviceID string, sc *hub.SafeConn) []outgoing {
	rl.mu.Lock()
	defer rl.mu.Unlock()

	rec, ok := rl.devices[deviceID]
	if !ok || rec.conn != sc {
		return nil
	}
	delete(rl.devices, deviceID)

	for code, entry := range rl.codes {
		if entry.ownerConn == sc || entry.ownerID == deviceID {
			delete(rl.codes, code)
		}
	}
	for pid, ps := range rl.pairSessions {
		if ps.ownerID == deviceID || ps.claimantID == deviceID {
			delete(rl.pairSessions, pid)
		}
	}

	var notify []outgoing
	for otherID := range rec.watch {
		other, exists := rl.devices[otherID]
		if !exists || other.conn == nil {
			continue
		}
		if _, mutual := other.watch[deviceID]; mutual {
			notify = append(notify, outgoing{
				conn: other.conn,
				payload: map[string]interface{}{
					"t":  "peerOffline",
					"id": deviceID,
				},
			})
		}
	}
	return notify
}

func (rl *Relay) handleFrame(deviceID string, sc *hub.SafeConn, f *inboundFrame) {
	switch f.Type {
	case "ping":
		_ = sc.WriteJSON(map[string]interface{}{
			"t":        "pong",
			"at":       f.At,
			"serverMs": rl.now(),
		})
	case "watch":
		rl.handleWatch(deviceID, sc, f.Peers)
	case "meta":
		rl.handleMeta(deviceID, sc, f.Name, f.App)
	case "genCode":
		rl.handleGenCode(deviceID, sc)
	case "claimCode":
		rl.handleClaimCode(deviceID, sc, f.Code)
	case "relay":
		rl.handleRelay(deviceID, sc, f)
	}
}

func (rl *Relay) handleWatch(deviceID string, sc *hub.SafeConn, peers []string) {
	newWatch := sanitizeWatch(peers, deviceID)
	var sends []outgoing

	rl.mu.Lock()
	rec, ok := rl.devices[deviceID]
	if !ok || rec.conn != sc {
		rl.mu.Unlock()
		return
	}
	oldWatch := rec.watch
	rec.watch = newWatch
	rec.lastSeenMs = rl.now()

	onlinePeers := make([]PeerMeta, 0)
	for otherID := range newWatch {
		other, exists := rl.devices[otherID]
		if !exists || other.conn == nil {
			continue
		}
		if _, mutual := other.watch[deviceID]; !mutual {
			continue
		}
		onlinePeers = append(onlinePeers, other.meta)
		if _, wasWatched := oldWatch[otherID]; !wasWatched {
			sends = append(sends, outgoing{
				conn: other.conn,
				payload: map[string]interface{}{
					"t":    "peerOnline",
					"peer": rec.meta,
				},
			})
		}
	}
	for oldID := range oldWatch {
		if _, still := newWatch[oldID]; still {
			continue
		}
		if other, exists := rl.devices[oldID]; exists && other.conn != nil {
			if _, mutual := other.watch[deviceID]; mutual {
				sends = append(sends, outgoing{
					conn: other.conn,
					payload: map[string]interface{}{
						"t":  "peerOffline",
						"id": deviceID,
					},
				})
			}
		}
	}
	sends = append(sends, outgoing{
		conn: sc,
		payload: map[string]interface{}{
			"t":           "peers",
			"onlinePeers": onlinePeers,
		},
	})
	rl.mu.Unlock()

	sendAll(sends)
}

func (rl *Relay) handleMeta(deviceID string, sc *hub.SafeConn, rawName, rawApp string) {
	var sends []outgoing
	rl.mu.Lock()
	rec, ok := rl.devices[deviceID]
	if !ok || rec.conn != sc {
		rl.mu.Unlock()
		return
	}
	name := strings.TrimSpace(rawName)
	if name != "" {
		if len(name) > 80 {
			name = name[:80]
		}
		rec.meta.Name = name
	}
	if strings.TrimSpace(rawApp) != "" {
		app := strings.TrimSpace(rawApp)
		if len(app) > 32 {
			app = app[:32]
		}
		rec.meta.App = app
	}
	meta := rec.meta
	for otherID := range rec.watch {
		other, exists := rl.devices[otherID]
		if !exists || other.conn == nil {
			continue
		}
		if _, mutual := other.watch[deviceID]; mutual {
			sends = append(sends, outgoing{
				conn: other.conn,
				payload: map[string]interface{}{
					"t":    "peerOnline",
					"peer": meta,
				},
			})
		}
	}
	rl.mu.Unlock()

	sendAll(sends)
}

func (rl *Relay) handleGenCode(deviceID string, sc *hub.SafeConn) {
	nowMs := rl.now()
	nowTime := time.UnixMilli(nowMs)

	rl.mu.Lock()
	rec, ok := rl.devices[deviceID]
	if !ok || rec.conn != sc {
		rl.mu.Unlock()
		return
	}
	if !rl.allowGenLocked(rec, nowTime) {
		rl.mu.Unlock()
		_ = sc.WriteJSON(map[string]interface{}{
			"t":       "pairCodeError",
			"code":    "rate_limited",
			"message": "Too many pair codes requested; try again in a minute.",
		})
		return
	}

	// Replace any previous un-claimed code for this device cleanly.
	for existingCode, entry := range rl.codes {
		if entry.ownerID == deviceID {
			delete(rl.codes, existingCode)
		}
	}

	code := rl.uniqueSixDigitLocked()
	if code == "" {
		rl.mu.Unlock()
		_ = sc.WriteJSON(map[string]interface{}{
			"t":       "pairCodeError",
			"code":    "unavailable",
			"message": "Could not allocate a pair code right now.",
		})
		return
	}
	rl.codes[code] = &pairCodeEntry{
		code:        code,
		ownerID:     deviceID,
		ownerConn:   sc,
		expiresAtMs: nowMs + CodeTTL.Milliseconds(),
	}
	rl.mu.Unlock()

	_ = sc.WriteJSON(map[string]interface{}{
		"t":            "pairCode",
		"code":         code,
		"expiresInSec": int(CodeTTL.Seconds()),
	})
}

func (rl *Relay) handleClaimCode(deviceID string, sc *hub.SafeConn, rawCode string) {
	code := normalizeDigits(rawCode)
	if len(code) != codeDigits {
		_ = sc.WriteJSON(map[string]interface{}{
			"t":       "pairCodeError",
			"code":    "invalid_code",
			"message": "Enter a valid 6-digit pairing code.",
		})
		return
	}

	nowMs := rl.now()
	nowTime := time.UnixMilli(nowMs)
	var sends []outgoing

	rl.mu.Lock()
	claimant, ok := rl.devices[deviceID]
	if !ok || claimant.conn != sc {
		rl.mu.Unlock()
		return
	}
	if !rl.allowClaimLocked(claimant, nowTime) {
		rl.mu.Unlock()
		_ = sc.WriteJSON(map[string]interface{}{
			"t":       "pairCodeError",
			"code":    "rate_limited",
			"message": "Too many pairing attempts; wait a minute and try again.",
		})
		return
	}
	entry, found := rl.codes[code]
	if !found || nowMs >= entry.expiresAtMs {
		if found {
			delete(rl.codes, code)
		}
		rl.mu.Unlock()
		_ = sc.WriteJSON(map[string]interface{}{
			"t":       "pairCodeError",
			"code":    "not_found",
			"message": "Pairing code not found or expired.",
		})
		return
	}
	if entry.ownerID == deviceID {
		rl.mu.Unlock()
		_ = sc.WriteJSON(map[string]interface{}{
			"t":       "pairCodeError",
			"code":    "self",
			"message": "Cannot pair a device with itself.",
		})
		return
	}
	owner, ownerOnline := rl.devices[entry.ownerID]
	if !ownerOnline || owner.conn == nil {
		delete(rl.codes, code)
		rl.mu.Unlock()
		_ = sc.WriteJSON(map[string]interface{}{
			"t":       "pairCodeError",
			"code":    "offline",
			"message": "The target device went offline.",
		})
		return
	}

	// Consume single-use code immediately and create a pair session bridging A & B.
	delete(rl.codes, code)
	pairID := randomHex(12)
	rl.pairSessions[pairID] = &pairSession{
		id:          pairID,
		ownerID:     owner.meta.ID,
		claimantID:  claimant.meta.ID,
		expiresAtMs: nowMs + PairSessionTTL.Milliseconds(),
	}

	sends = append(sends,
		outgoing{
			conn: owner.conn,
			payload: map[string]interface{}{
				"t":      "pairPeer",
				"pairId": pairID,
				"peer":   claimant.meta,
			},
		},
		outgoing{
			conn: sc,
			payload: map[string]interface{}{
				"t":      "pairMatched",
				"pairId": pairID,
				"peer":   owner.meta,
			},
		},
	)
	rl.mu.Unlock()

	sendAll(sends)
}

func (rl *Relay) handleRelay(fromID string, sc *hub.SafeConn, f *inboundFrame) {
	toID := strings.TrimSpace(f.To)
	if toID == "" || toID == fromID {
		return
	}
	kind := f.Kind
	if kind != "text" && kind != "bin" {
		return
	}
	if len(f.Data) == 0 || len(f.Data) > 400*1024 {
		return
	}

	nowMs := rl.now()
	var targetConn *hub.SafeConn
	var errPayload map[string]interface{}

	rl.mu.RLock()
	sender, senderOK := rl.devices[fromID]
	if !senderOK || sender.conn != sc {
		rl.mu.RUnlock()
		return
	}
	sender.lastSeenMs = nowMs

	target, targetOK := rl.devices[toID]
	authorized := false
	if f.PairID != "" {
		if ps, ok := rl.pairSessions[f.PairID]; ok && nowMs < ps.expiresAtMs {
			if (ps.ownerID == fromID && ps.claimantID == toID) ||
				(ps.ownerID == toID && ps.claimantID == fromID) {
				authorized = true
			}
		}
	}
	if !authorized && targetOK {
		_, fromWatchesTo := sender.watch[toID]
		_, toWatchesFrom := target.watch[fromID]
		authorized = fromWatchesTo && toWatchesFrom
	}

	if !authorized {
		errPayload = map[string]interface{}{
			"t":      "relayError",
			"to":     toID,
			"pairId": f.PairID,
			"code":   "unpaired",
		}
	} else if !targetOK || target.conn == nil {
		if f.PairID != "" {
			errPayload = map[string]interface{}{
				"t":      "relayError",
				"to":     toID,
				"pairId": f.PairID,
				"code":   "offline",
			}
		}
	} else {
		targetConn = target.conn
	}
	rl.mu.RUnlock()

	if errPayload != nil {
		_ = sc.WriteJSON(errPayload)
		return
	}
	if targetConn != nil {
		_ = targetConn.WriteJSON(map[string]interface{}{
			"t":      "relay",
			"from":   fromID,
			"pairId": f.PairID,
			"kind":   kind,
			"data":   f.Data,
		})
	}
}

// Sweep removes expired pairing codes, pairing sessions, and old rate buckets.
func (rl *Relay) Sweep(nowMs int64) {
	nowTime := time.UnixMilli(nowMs)
	rl.mu.Lock()
	defer rl.mu.Unlock()

	for code, entry := range rl.codes {
		if nowMs >= entry.expiresAtMs {
			delete(rl.codes, code)
		}
	}
	for pid, ps := range rl.pairSessions {
		if nowMs >= ps.expiresAtMs {
			delete(rl.pairSessions, pid)
		}
	}
	for k, bucket := range rl.codeLimits {
		if nowTime.Sub(bucket.windowStart) >= time.Minute {
			delete(rl.codeLimits, k)
		}
	}
	for k, bucket := range rl.claimLimits {
		if nowTime.Sub(bucket.windowStart) >= time.Minute {
			delete(rl.claimLimits, k)
		}
	}
}

// CloseAll notifies connected Connect clients and closes all active sockets cleanly.
func (rl *Relay) CloseAll(reason string) {
	rl.mu.Lock()
	conns := make([]*hub.SafeConn, 0, len(rl.devices))
	for id, rec := range rl.devices {
		if rec.conn != nil {
			conns = append(conns, rec.conn)
		}
		delete(rl.devices, id)
	}
	rl.codes = make(map[string]*pairCodeEntry)
	rl.pairSessions = make(map[string]*pairSession)
	rl.mu.Unlock()

	for _, sc := range conns {
		_ = sc.CloseGoingAway(reason)
	}
}

func (rl *Relay) ConnectionCount() int {
	rl.mu.RLock()
	defer rl.mu.RUnlock()
	return len(rl.devices)
}

func allowBucketLocked(buckets map[string]codeBucket, key string, limit int, now time.Time) bool {
	if limit <= 0 || key == "" {
		return true
	}
	bucket, exists := buckets[key]
	if !exists || now.Sub(bucket.windowStart) >= time.Minute {
		buckets[key] = codeBucket{windowStart: now, count: 1}
		return true
	}
	if bucket.count >= limit {
		return false
	}
	bucket.count++
	buckets[key] = bucket
	return true
}

func (rl *Relay) allowGenLocked(rec *deviceRecord, now time.Time) bool {
	if !allowBucketLocked(rl.codeLimits, "dev:"+rec.meta.ID, config.ConnectCodeRatePerMin, now) {
		return false
	}
	if rec.ip != "" && !allowBucketLocked(rl.codeLimits, "ip:"+rec.ip, config.ConnectCodeRatePerMin*2, now) {
		return false
	}
	return true
}

func (rl *Relay) allowClaimLocked(rec *deviceRecord, now time.Time) bool {
	if !allowBucketLocked(rl.claimLimits, "dev:"+rec.meta.ID, config.ConnectClaimRatePerMin, now) {
		return false
	}
	if rec.ip != "" && !allowBucketLocked(rl.claimLimits, "ip:"+rec.ip, config.ConnectClaimRatePerMin*2, now) {
		return false
	}
	return true
}

func (rl *Relay) uniqueSixDigitLocked() string {
	max := big.NewInt(1_000_000)
	for i := 0; i < 32; i++ {
		n, err := rand.Int(rand.Reader, max)
		if err != nil {
			return ""
		}
		candidate := fmt.Sprintf("%06d", n.Int64())
		if _, exists := rl.codes[candidate]; !exists {
			return candidate
		}
	}
	return ""
}

func sendAll(list []outgoing) {
	for _, item := range list {
		if item.conn != nil && item.payload != nil {
			_ = item.conn.WriteJSON(item.payload)
		}
	}
}

func validDeviceID(id string) bool {
	if len(id) < 4 || len(id) > 64 {
		return false
	}
	for _, r := range id {
		if (r >= 'a' && r <= 'z') || (r >= 'A' && r <= 'Z') || (r >= '0' && r <= '9') || r == '-' || r == '_' {
			continue
		}
		return false
	}
	return true
}

func normalizeToken(s, fallback string) string {
	trimmed := strings.ToLower(strings.TrimSpace(s))
	if trimmed == "" {
		return fallback
	}
	if len(trimmed) > 24 {
		return trimmed[:24]
	}
	return trimmed
}

func sanitizeWatch(list []string, ownID string) map[string]struct{} {
	out := make(map[string]struct{})
	for _, raw := range list {
		id := strings.TrimSpace(raw)
		if id == "" || id == ownID || !validDeviceID(id) {
			continue
		}
		out[id] = struct{}{}
		if len(out) >= MaxWatchPeers {
			break
		}
	}
	return out
}

func normalizeDigits(raw string) string {
	var b strings.Builder
	for _, r := range raw {
		if unicode.IsDigit(r) {
			b.WriteRune(r)
		}
	}
	return b.String()
}

func randomHex(nBytes int) string {
	b := make([]byte, nBytes)
	if _, err := rand.Read(b); err != nil {
		return fmt.Sprintf("%d", time.Now().UnixNano())
	}
	return hex.EncodeToString(b)
}
