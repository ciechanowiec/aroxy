package eu.ciechanowiec.aroxy.proxy.cursor;

import eu.ciechanowiec.aroxy.client.CursorTransport;
import eu.ciechanowiec.aroxy.proxy.ProxyListener;
import eu.ciechanowiec.aroxy.proxy.ProxyParts;
import eu.ciechanowiec.aroxy.proxy.VirtualThreadExchange;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import org.eclipse.jetty.http2.server.HTTP2CServerConnectionFactory;
import org.eclipse.jetty.server.HttpConfiguration;
import org.eclipse.jetty.server.HttpConnectionFactory;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.util.component.LifeCycle;

/**
 * Cursor's dual-protocol listener: HTTP/1.1 and cleartext HTTP/2 share one local port.
 */
public final class CursorProxyListener implements ProxyListener {

    private final Server server;
    private final ServerConnector connector;
    private final CursorRouter router;
    private final VirtualThreadExchange exchange;

    /**
     * Binds the listener to the given local host and port.
     *
     * @param host      the local host to bind
     * @param port      the port to bind, or 0 for an ephemeral one
     * @param parts     the obfuscator, upstream, audit log, and client profile the exchange is wired from
     * @param transport the client's transport, already narrowed to the shape this listener serves
     * @throws IOException if the server socket cannot be bound
     */
    public CursorProxyListener(
        String host, int port, ProxyParts parts, CursorTransport transport
    ) throws IOException {
        this.server = new Server();
        HttpConfiguration configuration = new HttpConfiguration();
        this.connector = new ServerConnector(
            this.server,
            new HttpConnectionFactory(configuration),
            new HTTP2CServerConnectionFactory(configuration)
        );
        this.connector.setHost(host);
        this.connector.setPort(port);
        this.server.addConnector(this.connector);
        this.router = new CursorRouter(parts, transport);
        this.exchange = new VirtualThreadExchange(this.router::serve);
        this.server.setHandler(this.exchange);
        this.connector.open();
    }

    @Override
    public void start() {
        LifeCycle.start(this.server);
    }

    @Override
    public int port() {
        return this.connector.getLocalPort();
    }

    // Drain, then stop, then close. The exchanges write their audit record and their wire dump after
    // the last byte reaches the agent, so they are given their chance to finish before the server that
    // is carrying them is torn down. Stopping first would cut short exactly what the drain is for.
    @Override
    public void stop(int delaySeconds) {
        this.server.setStopTimeout(TimeUnit.SECONDS.toMillis(delaySeconds));
        this.exchange.drain();
        LifeCycle.stop(this.server);
        this.router.close();
    }
}
