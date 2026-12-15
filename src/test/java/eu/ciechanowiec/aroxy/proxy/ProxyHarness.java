package eu.ciechanowiec.aroxy.proxy;

import eu.ciechanowiec.airness.Justification;
import eu.ciechanowiec.aroxy.client.BufferedTransport;
import eu.ciechanowiec.aroxy.client.ClaudeCode;
import eu.ciechanowiec.aroxy.client.ClientProfile;
import eu.ciechanowiec.aroxy.client.ClientTransport;
import eu.ciechanowiec.aroxy.client.Gateway;
import eu.ciechanowiec.aroxy.config.ConfigFile;
import eu.ciechanowiec.aroxy.config.EffectiveConfig;
import eu.ciechanowiec.aroxy.obfuscation.Obfuscator;
import eu.ciechanowiec.aroxy.obfuscation.Rule;
import eu.ciechanowiec.aroxy.obfuscation.Vault;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Wires a {@link ProxyServer} bound to port 0 in front of a {@link FakeUpstream}, using a real
 * {@link Obfuscator} compiled from a small rule set: a sensitive AWS-key regex and a non-sensitive
 * literal keyword. Exposes the client-facing base {@link URI} and the {@link AuditLog} so tests can drive the
 * proxy over real sockets and inspect the proof artifacts.
 *
 * <p>The listener serves whichever {@link ClientProfile} it is given, defaulting to
 * {@link ClaudeCode}, so the same harness drives any client's path scope and stream dialect.
 */
public final class ProxyHarness {

    public static final String SECRET = "AKIAIOSFODNN7EXAMPLE";
    @Justification(
        "kept with its logical owner"
    )
    @SuppressWarnings(
        "StaticMethodOnlyUsedInOneClass"
    )
    public static final String KEYWORD = "Helios";
    private static final String RULES = """
        [gateway]
        [rule]
        id = aws_key
        type = regex
        placeholder = AWS_KEY
        sensitive = true
        pattern = (?:AKIA|ASIA)[0-9A-Z]{16}
        [rule]
        id = codename
        type = literal
        placeholder = COMPANY
        value = Helios
        """;

    private final ProxyServer server;
    private final FakeUpstream upstream;
    private final AuditLog audit;

    public ProxyHarness(FakeUpstream upstream, Path logsDirectory) throws IOException {
        this(upstream, logsDirectory, ClaudeCode.profile());
    }

    /**
     * Serves a buffered client, whose listener is the JDK HTTP/1.1 one.
     *
     * @param upstream      the fake upstream the proxy forwards to
     * @param logsDirectory where the audit log and wire dumps go
     * @param profile       a client whose transport is a {@link BufferedTransport}
     * @throws IOException if the listener cannot be bound
     */
    public ProxyHarness(FakeUpstream upstream, Path logsDirectory, ClientProfile profile) throws IOException {
        this(
            upstream, logsDirectory, profile,
            (host, port, parts) -> new JdkProxyListener(
                host, port, parts, transport(parts.profile(), BufferedTransport.class)
            )
        );
    }

    /**
     * Serves a client through the listener the given binder binds, which is how the tests of an
     * agent-specific listener reach this harness without this package depending on that listener.
     *
     * @param upstream      the fake upstream the proxy forwards to
     * @param logsDirectory where the audit log and wire dumps go
     * @param profile       the client to serve
     * @param binder        binds the client's listener to port 0
     * @throws IOException if the listener cannot be bound
     */
    public ProxyHarness(
        FakeUpstream upstream, Path logsDirectory, ClientProfile profile, Binder binder
    ) throws IOException {
        this.upstream = upstream;
        Obfuscator obfuscator = obfuscator();
        this.audit = new AuditLog(logsDirectory);
        Gateway gateway = new Gateway(0, upstream.uri());
        ProxyParts parts = new ProxyParts(
            obfuscator, Upstream.forProfile(gateway, profile), this.audit, profile, logsDirectory
        );
        this.server = new ProxyServer(binder.bind(LocalHost.HOST, gateway.listenPort(), parts));
        this.server.start();
    }

    /**
     * Narrows a profile's transport to the shape the listener under test serves.
     *
     * @param <T>     the transport type
     * @param profile the client profile
     * @param type    the transport type the listener serves
     * @return the profile's transport as that type
     */
    public static <T extends ClientTransport> T transport(ClientProfile profile, Class<T> type) {
        return type.cast(profile.transport());
    }

    public URI base() {
        return URI.create("http://" + LocalHost.HOST + ":" + this.server.port());
    }

    public static Obfuscator obfuscator() {
        List<Rule> rules = EffectiveConfig.merge(List.of(ConfigFile.parse("test", RULES))).rules();
        return new Obfuscator(rules, new Vault(Optional.empty()));
    }

    public FakeUpstream upstream() {
        return this.upstream;
    }

    public TrafficTotals traffic() {
        return this.audit.traffic();
    }

    public void stop() {
        this.server.stopImmediately();
        this.upstream.stop();
    }

    /**
     * Binds the listener of the client a harness serves.
     */
    @FunctionalInterface
    public interface Binder {

        /**
         * Binds the listener.
         *
         * @param host  the local host to bind
         * @param port  the port to bind
         * @param parts the parts the exchange is wired from
         * @return the bound, not yet started listener
         * @throws IOException if the listener cannot be bound
         */
        ProxyListener bind(String host, int port, ProxyParts parts) throws IOException;
    }
}
