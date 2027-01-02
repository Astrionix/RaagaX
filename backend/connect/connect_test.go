package connect

import (
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/gorilla/websocket"
)

func dialConnectWS(t *testing.T, relay *Relay) (*httptest.Server, *websocket.Conn) {
	t.Helper()
	mux := http.NewServeMux()
	mux.HandleFunc("GET /ws/connect", relay.ServeWS)
	srv := httptest.NewServer(mux)
	wsURL := "ws" + strings.TrimPrefix(srv.URL, "http") + "/ws/connect"
	conn, _, err := websocket.DefaultDialer.Dial(wsURL, nil)
	if err != nil {
		srv.Close()
		t.Fatalf("dial ws: %v", err)
	}
	return srv, conn
}

func dialAnother(t *testing.T, srv *httptest.Server) *websocket.Conn {
	t.Helper()
	wsURL := "ws" + strings.TrimPrefix(srv.URL, "http") + "/ws/connect"
	conn, _, err := websocket.DefaultDialer.Dial(wsURL, nil)
	if err != nil {
		t.Fatalf("dial ws: %v", err)
	}
	return conn
}

func readFrame(t *testing.T, conn *websocket.Conn) map[string]interface{} {
	t.Helper()
	_ = conn.SetReadDeadline(time.Now().Add(2 * time.Second))
	var out map[string]interface{}
	if err := conn.ReadJSON(&out); err != nil {
		t.Fatalf("read frame: %v", err)
	}
	return out
}

func TestSixDigitPairingAndRelayLifecycle(t *testing.T) {
	now := int64(1_700_000_000_000)
	relay := NewRelay()
	relay.now = func() int64 { return now }

	srv, connA := dialConnectWS(t, relay)
	defer srv.Close()
	defer connA.Close()

	if err := connA.WriteJSON(map[string]interface{}{
		"t":        "register",
		"deviceId": "phone_aaa111",
		"secret":   "secret-phone-0123456789abcdef",
		"name":     "Pixel 9",
		"platform": "android",
		"form":     "phone",
	}); err != nil {
		t.Fatalf("register A: %v", err)
	}
	regA := readFrame(t, connA)
	if regA["t"] != "registered" {
		t.Fatalf("expected registered for A, got %v", regA)
	}

	connB := dialAnother(t, srv)
	defer connB.Close()
	if err := connB.WriteJSON(map[string]interface{}{
		"t":        "register",
		"deviceId": "desktop_bbb222",
		"secret":   "secret-pc-0123456789abcdef",
		"name":     "Workstation",
		"platform": "windows",
		"form":     "desktop",
	}); err != nil {
		t.Fatalf("register B: %v", err)
	}
	regB := readFrame(t, connB)
	if regB["t"] != "registered" {
		t.Fatalf("expected registered for B, got %v", regB)
	}

	// Unpaired relay must be rejected cleanly.
	if err := connB.WriteJSON(map[string]interface{}{
		"t":    "relay",
		"to":   "phone_aaa111",
		"kind": "text",
		"data": `{"t":"hello"}`,
	}); err != nil {
		t.Fatalf("relay unpaired: %v", err)
	}
	errFrame := readFrame(t, connB)
	if errFrame["t"] != "relayError" || errFrame["code"] != "unpaired" {
		t.Fatalf("expected relayError unpaired, got %v", errFrame)
	}

	// A generates a 6-digit pairing code.
	if err := connA.WriteJSON(map[string]interface{}{"t": "genCode"}); err != nil {
		t.Fatalf("genCode: %v", err)
	}
	codeFrame := readFrame(t, connA)
	if codeFrame["t"] != "pairCode" {
		t.Fatalf("expected pairCode, got %v", codeFrame)
	}
	code, _ := codeFrame["code"].(string)
	if len(code) != 6 {
		t.Fatalf("expected 6-digit code, got %q", code)
	}

	// B claims with spacing/hyphen formatting.
	formatted := code[:3] + " - " + code[3:]
	if err := connB.WriteJSON(map[string]interface{}{
		"t":    "claimCode",
		"code": formatted,
	}); err != nil {
		t.Fatalf("claimCode: %v", err)
	}

	matchedA := readFrame(t, connA)
	matchedB := readFrame(t, connB)
	if matchedA["t"] != "pairPeer" || matchedB["t"] != "pairMatched" {
		t.Fatalf("unexpected match frames: A=%v B=%v", matchedA, matchedB)
	}
	pairID, _ := matchedB["pairId"].(string)
	if pairID == "" || pairID != matchedA["pairId"] {
		t.Fatalf("mismatched pairId: A=%v B=%v", matchedA["pairId"], matchedB["pairId"])
	}

	// Code cannot be reused a second time.
	if err := connB.WriteJSON(map[string]interface{}{"t": "claimCode", "code": code}); err != nil {
		t.Fatalf("reuse claimCode: %v", err)
	}
	reuseErr := readFrame(t, connB)
	if reuseErr["t"] != "pairCodeError" || reuseErr["code"] != "not_found" {
		t.Fatalf("expected pairCodeError not_found on reuse, got %v", reuseErr)
	}

	// Encrypted/handshake frames can relay using pairId before watch lists are committed.
	if err := connB.WriteJSON(map[string]interface{}{
		"t":      "relay",
		"to":     "phone_aaa111",
		"pairId": pairID,
		"kind":   "text",
		"data":   `{"t":"hello","v":1}`,
	}); err != nil {
		t.Fatalf("relay handshake: %v", err)
	}
	relayed := readFrame(t, connA)
	if relayed["t"] != "relay" || relayed["from"] != "desktop_bbb222" || relayed["kind"] != "text" {
		t.Fatalf("unexpected relayed handshake: %v", relayed)
	}

	// Mutual watch grants permanent discovery and encrypted binary relay without pairId.
	_ = connA.WriteJSON(map[string]interface{}{"t": "watch", "peers": []string{"desktop_bbb222"}})
	peersA1 := readFrame(t, connA)
	if peersA1["t"] != "peers" {
		t.Fatalf("expected peers ack, got %v", peersA1)
	}

	_ = connB.WriteJSON(map[string]interface{}{"t": "watch", "peers": []string{"phone_aaa111"}})
	onlineOnA := readFrame(t, connA)
	if onlineOnA["t"] != "peerOnline" {
		t.Fatalf("expected peerOnline on A once mutual, got %v", onlineOnA)
	}
	peersB := readFrame(t, connB)
	onlineList, _ := peersB["onlinePeers"].([]interface{})
	if peersB["t"] != "peers" || len(onlineList) != 1 {
		t.Fatalf("expected 1 mutual peer for B, got %v", peersB)
	}

	if err := connA.WriteJSON(map[string]interface{}{
		"t":    "relay",
		"to":   "desktop_bbb222",
		"kind": "bin",
		"data": "c2VhbGVkLWZyYW1l",
	}); err != nil {
		t.Fatalf("relay bin: %v", err)
	}
	binFrame := readFrame(t, connB)
	if binFrame["t"] != "relay" || binFrame["from"] != "phone_aaa111" || binFrame["kind"] != "bin" {
		t.Fatalf("unexpected binary relay: %v", binFrame)
	}
}

func TestConnectRejectsSpoofedSecretAndSweepsExpiredCodes(t *testing.T) {
	now := int64(1_700_000_000_000)
	relay := NewRelay()
	relay.now = func() int64 { return now }

	srv, conn1 := dialConnectWS(t, relay)
	defer srv.Close()
	defer conn1.Close()

	_ = conn1.WriteJSON(map[string]interface{}{
		"t":        "register",
		"deviceId": "tv_livingroom1",
		"secret":   "tv-secret-0123456789abcdef",
		"name":     "Living Room TV",
		"platform": "android",
		"form":     "tv",
	})
	_ = readFrame(t, conn1)

	// Attacker claiming same deviceId with different secret must fail cleanly.
	connSpoof := dialAnother(t, srv)
	defer connSpoof.Close()
	_ = connSpoof.WriteJSON(map[string]interface{}{
		"t":        "register",
		"deviceId": "tv_livingroom1",
		"secret":   "attacker-wrong-secret-012345",
		"name":     "Attacker",
		"platform": "web",
		"form":     "browser",
	})
	errFrame := readFrame(t, connSpoof)
	if errFrame["t"] != "error" || errFrame["code"] != "unauthorized" {
		t.Fatalf("expected unauthorized error for spoofed secret, got %v", errFrame)
	}

	// Code generation & Sweep after TTL.
	_ = conn1.WriteJSON(map[string]interface{}{"t": "genCode"})
	codeFrame := readFrame(t, conn1)
	if codeFrame["t"] != "pairCode" {
		t.Fatalf("expected pairCode, got %v", codeFrame)
	}
	now += int64(CodeTTL/time.Millisecond) + 1
	relay.Sweep(now)

	relay.mu.RLock()
	codeCount := len(relay.codes)
	relay.mu.RUnlock()
	if codeCount != 0 {
		t.Fatalf("expected expired codes to be swept, got %d", codeCount)
	}

	if relay.ConnectionCount() != 1 {
		t.Fatalf("expected 1 active connection before CloseAll, got %d", relay.ConnectionCount())
	}
	relay.CloseAll("test shutdown")
	if relay.ConnectionCount() != 0 {
		t.Fatalf("expected 0 active connections after CloseAll, got %d", relay.ConnectionCount())
	}
}

func TestConnectRateLimitsClaimsAndSweepsBuckets(t *testing.T) {
	now := int64(1_700_000_000_000)
	relay := NewRelay()
	relay.now = func() int64 { return now }

	srv, connA := dialConnectWS(t, relay)
	defer srv.Close()
	defer connA.Close()

	_ = connA.WriteJSON(map[string]interface{}{
		"t":        "register",
		"deviceId": "claim_flood_01",
		"secret":   "flood-secret-0123456789abcdef",
		"name":     "Tester",
		"platform": "web",
		"form":     "browser",
	})
	_ = readFrame(t, connA)

	for i := 0; i < 10; i++ {
		if err := connA.WriteJSON(map[string]interface{}{"t": "claimCode", "code": "000000"}); err != nil {
			t.Fatalf("claimCode #%d: %v", i, err)
		}
		errFrame := readFrame(t, connA)
		if errFrame["t"] != "pairCodeError" || errFrame["code"] != "not_found" {
			t.Fatalf("attempt %d expected not_found, got %v", i, errFrame)
		}
	}

	// 11th claim attempt in the same minute must be rate-limited.
	if err := connA.WriteJSON(map[string]interface{}{"t": "claimCode", "code": "000000"}); err != nil {
		t.Fatalf("claimCode #11: %v", err)
	}
	limited := readFrame(t, connA)
	if limited["t"] != "pairCodeError" || limited["code"] != "rate_limited" {
		t.Fatalf("expected rate_limited on 11th claim, got %v", limited)
	}

	// Advance 61s and Sweep: buckets clear cleanly and claims resume.
	now += 61_000
	relay.Sweep(now)
	relay.mu.RLock()
	remaining := len(relay.claimLimits)
	relay.mu.RUnlock()
	if remaining != 0 {
		t.Fatalf("expected claimLimits swept after 61s, got %d", remaining)
	}
}
