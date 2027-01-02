package hub

import (
	"errors"
	"net"
	"sync"
	"time"

	"github.com/gorilla/websocket"
)

const (
	writeTimeout   = 5 * time.Second
	sendQueueDepth = 64
)

var errSendQueueFull = errors.New("websocket outbound queue full")

type outPacket struct {
	payload    interface{}
	closeAfter bool
	closeCode  int
	closeText  string
}

// SafeConn wraps *websocket.Conn with a bounded non-blocking outbound queue so
// slow or stalled clients never block room heartbeats or other sockets.
type SafeConn struct {
	conn      *websocket.Conn
	send      chan outPacket
	done      chan struct{}
	finished  chan struct{}
	closeOnce sync.Once
}

func NewSafeConn(conn *websocket.Conn) *SafeConn {
	sc := &SafeConn{
		conn:     conn,
		send:     make(chan outPacket, sendQueueDepth),
		done:     make(chan struct{}),
		finished: make(chan struct{}),
	}
	go sc.writeLoop()
	return sc
}

func (s *SafeConn) writeLoop() {
	defer close(s.finished)
	defer s.closeUnderlying()

	for {
		select {
		case <-s.done:
			return
		case pkt := <-s.send:
			if pkt.payload != nil && s.conn != nil {
				_ = s.conn.SetWriteDeadline(time.Now().Add(writeTimeout))
				if err := s.conn.WriteJSON(pkt.payload); err != nil {
					return
				}
			}
			if pkt.closeAfter {
				if s.conn != nil && pkt.closeCode != 0 {
					_ = s.conn.WriteControl(
						websocket.CloseMessage,
						websocket.FormatCloseMessage(pkt.closeCode, pkt.closeText),
						time.Now().Add(time.Second),
					)
				}
				return
			}
		}
	}
}

func (s *SafeConn) WriteJSON(v interface{}) error {
	return s.enqueue(outPacket{payload: v})
}

func (s *SafeConn) enqueue(pkt outPacket) error {
	select {
	case <-s.done:
		return net.ErrClosed
	default:
	}

	select {
	case <-s.done:
		return net.ErrClosed
	case s.send <- pkt:
		return nil
	default:
		// Slow/unresponsive client backed up past sendQueueDepth; evict so it
		// cannot consume unbounded memory or stall broadcasts.
		_ = s.Close()
		return errSendQueueFull
	}
}

// SendAndClose enqueues a final payload and gracefully closes the connection.
func (s *SafeConn) SendAndClose(v interface{}) error {
	err := s.enqueue(outPacket{
		payload:    v,
		closeAfter: true,
		closeCode:  websocket.CloseNormalClosure,
	})
	if err != nil {
		_ = s.Close()
	}
	return err
}

func (s *SafeConn) CloseGoingAway(reason string) error {
	err := s.enqueue(outPacket{
		closeAfter: true,
		closeCode:  websocket.CloseGoingAway,
		closeText:  reason,
	})
	if err != nil {
		return s.Close()
	}
	return nil
}

func (s *SafeConn) closeUnderlying() {
	s.closeOnce.Do(func() {
		close(s.done)
		if s.conn != nil {
			_ = s.conn.Close()
		}
	})
}

func (s *SafeConn) Close() error {
	s.closeUnderlying()
	return nil
}

// Hub coordinates active WebSocket connections across rooms.
type Hub struct {
	mu      sync.RWMutex
	sockets map[string]map[string]*SafeConn // code -> memberId -> SafeConn
}

func NewHub() *Hub {
	return &Hub{
		sockets: make(map[string]map[string]*SafeConn),
	}
}

func (h *Hub) Attach(code, memberId string, conn *websocket.Conn) *SafeConn {
	sc := NewSafeConn(conn)
	h.mu.Lock()
	room, ok := h.sockets[code]
	if !ok {
		room = make(map[string]*SafeConn)
		h.sockets[code] = room
	}
	prev := room[memberId]
	room[memberId] = sc
	h.mu.Unlock()

	// Close previous connection outside lock so it doesn't stall other parties.
	if prev != nil && prev != sc {
		_ = prev.Close()
	}
	return sc
}

// IsCurrent reports whether the member is still using this connection.
func (h *Hub) IsCurrent(code, memberId string, sc *SafeConn) bool {
	h.mu.RLock()
	defer h.mu.RUnlock()
	return h.sockets[code][memberId] == sc
}

// Detach reports whether this connection was still registered for the member.
func (h *Hub) Detach(code, memberId string, sc *SafeConn) bool {
	h.mu.Lock()
	defer h.mu.Unlock()

	room, ok := h.sockets[code]
	if !ok || room[memberId] != sc {
		return false
	}
	delete(room, memberId)
	if len(room) == 0 {
		delete(h.sockets, code)
	}
	return true
}

func (h *Hub) DropParty(code string) {
	h.mu.Lock()
	room := h.sockets[code]
	delete(h.sockets, code)
	h.mu.Unlock()

	if room != nil {
		for _, sc := range room {
			_ = sc.Close()
		}
	}
}

// CloseAll notifies connected clients that the server is shutting down and
// closes all tracked WebSocket connections cleanly.
func (h *Hub) CloseAll(reason string) {
	h.mu.Lock()
	all := make([]*SafeConn, 0)
	for code, room := range h.sockets {
		for _, sc := range room {
			all = append(all, sc)
		}
		delete(h.sockets, code)
	}
	h.mu.Unlock()

	for _, sc := range all {
		_ = sc.CloseGoingAway(reason)
	}
	deadline := time.After(2 * time.Second)
	for _, sc := range all {
		select {
		case <-sc.finished:
		case <-deadline:
			_ = sc.Close()
		}
	}
}

func (h *Hub) ConnectionCount() int {
	h.mu.RLock()
	defer h.mu.RUnlock()
	total := 0
	for _, room := range h.sockets {
		total += len(room)
	}
	return total
}

func (h *Hub) MembersOnline(code string) []string {
	h.mu.RLock()
	defer h.mu.RUnlock()

	room := h.sockets[code]
	if room == nil {
		return nil
	}
	members := make([]string, 0, len(room))
	for mid := range room {
		members = append(members, mid)
	}
	return members
}

func (h *Hub) ActiveCodes() []string {
	h.mu.RLock()
	defer h.mu.RUnlock()

	codes := make([]string, 0, len(h.sockets))
	for c := range h.sockets {
		codes = append(codes, c)
	}
	return codes
}

func (h *Hub) Send(code, memberId string, payload interface{}) {
	h.mu.RLock()
	room := h.sockets[code]
	var target *SafeConn
	if room != nil {
		target = room[memberId]
	}
	h.mu.RUnlock()

	if target != nil {
		_ = target.WriteJSON(payload)
	}
}

// KickMember sends a final bye payload and closes that member's connection cleanly.
func (h *Hub) KickMember(code, memberId string, payload interface{}) {
	h.mu.Lock()
	room := h.sockets[code]
	var target *SafeConn
	if room != nil {
		target = room[memberId]
		if target != nil {
			delete(room, memberId)
			if len(room) == 0 {
				delete(h.sockets, code)
			}
		}
	}
	h.mu.Unlock()

	if target != nil {
		_ = target.SendAndClose(payload)
	}
}

func (h *Hub) CloseMember(code, memberId string) {
	h.mu.Lock()
	room := h.sockets[code]
	var target *SafeConn
	if room != nil {
		target = room[memberId]
		if target != nil {
			delete(room, memberId)
			if len(room) == 0 {
				delete(h.sockets, code)
			}
		}
	}
	h.mu.Unlock()
	if target != nil {
		_ = target.Close()
	}
}

func (h *Hub) Broadcast(code string, payload interface{}, skipMemberId string) {
	h.mu.RLock()
	room := h.sockets[code]
	if room == nil || len(room) == 0 {
		h.mu.RUnlock()
		return
	}
	targets := make([]*SafeConn, 0, len(room))
	for mid, sc := range room {
		if mid != skipMemberId {
			targets = append(targets, sc)
		}
	}
	h.mu.RUnlock()

	for _, sc := range targets {
		_ = sc.WriteJSON(payload)
	}
}
