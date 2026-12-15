package eu.ciechanowiec.aroxy.proxy.cursor;

import eu.ciechanowiec.aroxy.client.CursorCli;
import eu.ciechanowiec.aroxy.client.CursorTransport;
import eu.ciechanowiec.aroxy.proxy.FakeUpstream;
import eu.ciechanowiec.aroxy.proxy.ProxyHarness;
import java.io.IOException;
import java.nio.file.Path;
import lombok.experimental.UtilityClass;

/**
 * Starts a {@link ProxyHarness} that serves the Cursor CLI through its own {@link CursorProxyListener}.
 */
@UtilityClass
final class CursorHarness {

    static ProxyHarness start(FakeUpstream upstream, Path logsDirectory) throws IOException {
        return new ProxyHarness(
            upstream, logsDirectory, CursorCli.profile(),
            (host, port, parts) -> new CursorProxyListener(
                host, port, parts, ProxyHarness.transport(parts.profile(), CursorTransport.class)
            )
        );
    }
}
