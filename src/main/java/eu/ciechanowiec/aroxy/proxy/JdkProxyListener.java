package eu.ciechanowiec.aroxy.proxy;

import com.sun.net.httpserver.HttpServer;
import eu.ciechanowiec.aroxy.client.BufferedTransport;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * The HTTP/1.1 listener used by buffered agent protocols.
 */
public final class JdkProxyListener implements ProxyListener {

    private static final int DRAIN_SECONDS = 1;
    private final HttpServer server;
    private final ExecutorService executor;

    /**
     * Binds the listener to the given local host and port.
     *
     * @param host      the local host to bind
     * @param port      the port to bind, or 0 for an ephemeral one
     * @param parts     the obfuscator, upstream, audit log, and client profile the exchange is wired from
     * @param transport the client's transport, already narrowed to the shape this listener serves
     * @throws IOException if the server socket cannot be bound
     */
    public JdkProxyListener(
        String host, int port, ProxyParts parts, BufferedTransport transport
    ) throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(host, port), 0);
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
        this.server.createContext("/", new ProxyExchange(parts, transport));
        this.server.setExecutor(this.executor);
    }

    @Override
    public void start() {
        this.server.start();
    }

    @Override
    public int port() {
        return this.server.getAddress().getPort();
    }

    @Override
    public void stop(int delaySeconds) {
        this.server.stop(delaySeconds);
        this.executor.shutdown();
        if (!awaitTermination(this.executor)) {
            this.executor.shutdownNow();
        }
    }

    private static boolean awaitTermination(ExecutorService executor) {
        try {
            return executor.awaitTermination(DRAIN_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
