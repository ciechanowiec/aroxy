package eu.ciechanowiec.aroxy.proxy.copilot;

import eu.ciechanowiec.aroxy.client.CopilotTransport;
import eu.ciechanowiec.aroxy.proxy.CopilotFixtures;
import eu.ciechanowiec.aroxy.proxy.FakeUpstream;
import eu.ciechanowiec.aroxy.proxy.ProxyHarness;
import java.io.IOException;
import java.nio.file.Path;
import lombok.experimental.UtilityClass;

/**
 * Starts a {@link ProxyHarness} that serves the GitHub Copilot CLI through its own
 * {@link CopilotProxyListener}.
 */
@UtilityClass
final class CopilotHarness {

    private static final int EPHEMERAL = 0;

    static ProxyHarness start(FakeUpstream upstream, Path logsDirectory) throws IOException {
        return start(upstream, logsDirectory, EPHEMERAL);
    }

    static ProxyHarness start(FakeUpstream upstream, Path logsDirectory, int listenPort) throws IOException {
        return new ProxyHarness(
            upstream, logsDirectory, CopilotFixtures.profile(),
            (host, _, parts) -> new CopilotProxyListener(
                host, listenPort, parts, ProxyHarness.transport(parts.profile(), CopilotTransport.class)
            )
        );
    }
}
