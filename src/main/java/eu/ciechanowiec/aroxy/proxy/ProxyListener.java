package eu.ciechanowiec.aroxy.proxy;

/**
 * The lifecycle shared by the JDK HTTP/1.1 listener, Cursor's HTTP/1.1 + HTTP/2 listener, and GitHub
 * Copilot's forward-proxy listener.
 */
public interface ProxyListener {

    /**
     * Starts accepting connections on the bound socket.
     */
    void start();

    /**
     * The port the listener is bound to.
     *
     * @return the bound port
     */
    int port();

    /**
     * Stops accepting connections and drains the exchanges in flight.
     *
     * @param delaySeconds how long the exchanges in flight may take to finish
     */
    void stop(int delaySeconds);
}
