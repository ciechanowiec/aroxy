package eu.ciechanowiec.aroxy.proxy;

import eu.ciechanowiec.aroxy.client.Gateway;

/**
 * One client's local listener, bound to the local host {@code 127.0.0.1} and to that client's
 * {@link Gateway} port (port 0 binds an ephemeral port, exposed via {@link #port()} for tests).
 * Buffered clients use the JDK HTTP/1.1 server. Cursor uses a dual HTTP/1.1 and cleartext HTTP/2
 * listener because its native bidirectional agent stream uses HTTP/2.
 *
 * <p>The daemon chooses the listener from the client's sealed transport, so each listener receives its
 * transport already narrowed and this package depends on none of the agent-specific listeners.
 *
 * <p>The daemon binds one of these per registered client, which is what lets a single daemon serve
 * several agents while each socket keeps one unambiguous upstream.
 */
public final class ProxyServer {

    private static final int STOP_DELAY_SECONDS = 1;
    private final ProxyListener listener;

    /**
     * Wraps the listener bound for one client.
     *
     * @param listener the listener bound to the client's local host and gateway port
     */
    public ProxyServer(ProxyListener listener) {
        this.listener = listener;
    }

    /**
     * Starts accepting connections on the bound socket.
     */
    public void start() {
        this.listener.start();
    }

    /**
     * The actual bound port, useful when the configured port was {@code 0} (an ephemeral port).
     *
     * @return the port the server is listening on
     */
    public int port() {
        return this.listener.port();
    }

    /**
     * Stops the server with a short grace delay and drains the worker pool.
     */
    public void stop() {
        this.listener.stop(STOP_DELAY_SECONDS);
    }

    void stopImmediately() {
        this.listener.stop(0);
    }
}
