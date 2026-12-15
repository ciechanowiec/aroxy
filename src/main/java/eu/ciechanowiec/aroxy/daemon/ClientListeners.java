package eu.ciechanowiec.aroxy.daemon;

import eu.ciechanowiec.airness.Justification;
import eu.ciechanowiec.aroxy.client.BufferedTransport;
import eu.ciechanowiec.aroxy.client.CopilotTransport;
import eu.ciechanowiec.aroxy.client.CursorTransport;
import eu.ciechanowiec.aroxy.proxy.JdkProxyListener;
import eu.ciechanowiec.aroxy.proxy.ProxyListener;
import eu.ciechanowiec.aroxy.proxy.ProxyParts;
import eu.ciechanowiec.aroxy.proxy.copilot.CopilotProxyListener;
import eu.ciechanowiec.aroxy.proxy.cursor.CursorProxyListener;
import java.io.IOException;
import lombok.experimental.UtilityClass;

/**
 * Picks each client's listener off its sealed transport. The choice is exhaustive and each listener
 * receives its transport already narrowed, so nothing downstream has to ask a profile for a shape it may
 * not have. It lives in the daemon, which composes the proxy, so the shared {@code proxy} package depends
 * on none of the agent-specific listeners.
 */
@UtilityClass
final class ClientListeners {

    /**
     * Binds the listener of one client to the given local host and port.
     *
     * @param host  the local host to bind
     * @param port  the client's gateway port
     * @param parts the parts the client's exchange is wired from
     * @return the bound, not yet started listener
     * @throws IOException if the server socket cannot be bound
     */
    @Justification(
        "ClientProfile rejects a null transport before a listener can be bound"
    )
    @SuppressWarnings(
        "MissingNullCaseInSwitch"
    )
    static ProxyListener bind(String host, int port, ProxyParts parts) throws IOException {
        return switch (parts.profile().transport()) {
            case CopilotTransport copilot -> new CopilotProxyListener(host, port, parts, copilot);
            case CursorTransport cursor -> new CursorProxyListener(host, port, parts, cursor);
            case BufferedTransport buffered -> new JdkProxyListener(host, port, parts, buffered);
        };
    }
}
