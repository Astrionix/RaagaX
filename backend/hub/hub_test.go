package hub

import (
	"net"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"github.com/gorilla/websocket"
)

type stallConn struct {
	net.Conn
	stall   *atomic.Bool
	unblock <-chan struct{}
}

func (c *stallConn) Write(b []byte) (int, error) {
	if c.stall != nil && c.stall.Load() {
		<-c.unblock
		return 0, net.ErrClosed
	}
	return c.Conn.Write(b)
}

func dialTestWS(t *testing.T, h *Hub, code, memberId string, stall *atomic.Bool, unblock <-chan struct{}) (*websocket.Conn, *SafeConn) {
	t.Helper()
	attached := make(chan *SafeConn, 1)
	upgrader := websocket.Upgrader{CheckOrigin: func(*http.Request) bool { return true }}

	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("listen: %v", err)
	}
	wrappedLn := &stallListener{Listener: ln, stall: stall, unblock: unblock}

	srv := &httptest.Server{
		Listener: wrappedLn,
		Config: &http.Server{
			Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				c, err := upgrader.Upgrade(w, r, nil)
				if err != nil {
					t.Errorf("upgrade error: %v", err)
					return
				}
				sc := h.Attach(code, memberId, c)
				attached <- sc
				for {
					if _, _, err := c.ReadMessage(); err != nil {
						_ = sc.Close()
						return
					}
				}
			}),
		},
	}
	srv.Start()
	t.Cleanup(srv.Close)

	wsURL := "ws" + strings.TrimPrefix(srv.URL, "http")
	client, _, err := websocket.DefaultDialer.Dial(wsURL, nil)
	if err != nil {
		t.Fatalf("dial %s: %v", memberId, err)
	}
	t.Cleanup(func() { _ = client.Close() })

	select {
	case sc := <-attached:
		return client, sc
	case <-time.After(2 * time.Second):
		t.Fatalf("timeout waiting for Attach(%s)", memberId)
		return nil, nil
	}
}

type stallListener struct {
	net.Listener
	stall   *atomic.Bool
	unblock <-chan struct{}
}

func (l *stallListener) Accept() (net.Conn, error) {
	c, err := l.Listener.Accept()
	if err != nil || l.stall == nil {
		return c, err
	}
	return &stallConn{Conn: c, stall: l.stall, unblock: l.unblock}, nil
}

func TestHubBroadcastIsNonBlockingAndDeliversToHealthyPeer(t *testing.T) {
	h := NewHub()

	var stall atomic.Bool
	unblock := make(chan struct{})
	t.Cleanup(func() { close(unblock) })

	healthyClient, _ := dialTestWS(t, h, "ROOM01", "m1", nil, nil)
	_, slowConn := dialTestWS(t, h, "ROOM01", "m2", &stall, unblock)

	// Drain healthyClient concurrently as a real listener would.
	gotMarker := make(chan struct{}, 1)
	go func() {
		for {
			var f map[string]interface{}
			if err := healthyClient.ReadJSON(&f); err != nil {
				return
			}
			if f["marker"] == "live" {
				select {
				case gotMarker <- struct{}{}:
				default:
				}
			}
		}
	}()

	// Stall writes on slowConn cleanly after WebSocket upgrade finished.
	stall.Store(true)

	start := time.Now()
	for i := 0; i < sendQueueDepth+5; i++ {
		h.Broadcast("ROOM01", map[string]interface{}{"type": "state", "seq": i}, "")
		// Yield briefly so healthyClient drains smoothly while slowConn backs up.
		time.Sleep(time.Millisecond)
	}
	h.Broadcast("ROOM01", map[string]interface{}{"type": "state", "marker": "live"}, "")
	if elapsed := time.Since(start); elapsed > 500*time.Millisecond {
		t.Fatalf("Broadcast stalled behind hung client (%v)", elapsed)
	}

	// Slow connection should have been evicted once its send queue saturated.
	select {
	case <-slowConn.done:
	case <-time.After(2 * time.Second):
		t.Fatalf("expected stalled slowConn to be closed/evicted when queue filled")
	}

	select {
	case <-gotMarker:
	case <-time.After(2 * time.Second):
		t.Fatalf("healthy client did not receive live marker frame while sibling stalled")
	}
}

func TestHubKickMemberDeliversByeAndCloseAllDropsSockets(t *testing.T) {
	h := NewHub()
	c1, _ := dialTestWS(t, h, "KICK01", "host", nil, nil)
	c2, _ := dialTestWS(t, h, "KICK01", "guest", nil, nil)

	if got := h.ConnectionCount(); got != 2 {
		t.Fatalf("ConnectionCount() = %d, want 2", got)
	}

	h.KickMember("KICK01", "guest", map[string]interface{}{
		"type":   "bye",
		"reason": "kicked",
	})

	_ = c2.SetReadDeadline(time.Now().Add(2 * time.Second))
	var bye map[string]interface{}
	if err := c2.ReadJSON(&bye); err != nil {
		t.Fatalf("expected bye frame on kicked client: %v", err)
	}
	if bye["reason"] != "kicked" {
		t.Fatalf("expected reason=kicked, got %v", bye["reason"])
	}
	if got := h.ConnectionCount(); got != 1 {
		t.Fatalf("ConnectionCount() after kick = %d, want 1", got)
	}

	h.CloseAll("server shutting down")
	if got := h.ConnectionCount(); got != 0 {
		t.Fatalf("ConnectionCount() after CloseAll = %d, want 0", got)
	}

	_ = c1.SetReadDeadline(time.Now().Add(2 * time.Second))
	if _, _, err := c1.ReadMessage(); err == nil {
		t.Fatalf("expected remaining client socket to be closed after CloseAll")
	}
}
