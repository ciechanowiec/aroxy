package eu.ciechanowiec.aroxy.proxy;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import eu.ciechanowiec.airness.Justification;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import lombok.SneakyThrows;
import lombok.experimental.UtilityClass;

/**
 * Reads the trail a transformed request leaves: the request and response lines of the audit log and the
 * two wire dumps those lines point at, joined by one stamp.
 */
@UtilityClass
public final class AuditTrail {

    private static final String REQUEST = "REQUEST";
    private static final String RESPONSE = "RESPONSE";

    // The request line, the response line, and both dumps, all carrying the one stamp that joins them.
    // The dump names are asserted against the kind the client actually writes, so a client whose bytes
    // are framed binary is not silently accepted under a name promising JSON.
    @SneakyThrows
    public static void assertTrail(Path logs, CharSequence endpoint, WireBody kind) {
        String audit = audit(logs);
        assertTrue(hasLine(audit, REQUEST, endpoint), "a request line for " + endpoint + ": " + audit);
        assertTrue(hasLine(audit, RESPONSE, endpoint), "a response line for " + endpoint + ": " + audit);
        String stamp = stampFrom(audit);
        assertFalse(stamp.isBlank(), "the audit line carries a stamp: " + audit);
        List<String> dumps = dumpNames(logs);
        assertTrue(
            dumps.stream().anyMatch(name -> name.equals(kind.requestFile(stamp))),
            "the redacted request was dumped under the audited stamp " + stamp + ": " + dumps
        );
        assertTrue(
            dumps.stream().anyMatch(name -> name.equals(kind.responseFile(stamp))),
            "the raw response was dumped under the audited stamp " + stamp + ": " + dumps
        );
        assertDumpsCarryContent(logs, stamp, kind);
    }

    // A dump that exists but is empty proves nothing, so the bytes matter as much as the file. The
    // request dump must hold what was actually sent, which is the token rather than the secret. The
    // bytes are decoded leniently because a framed dump is not valid UTF-8 by construction, and what
    // is being looked for in it is an ASCII token that survives the decoding either way.
    @SneakyThrows
    private static void assertDumpsCarryContent(Path logs, String stamp, WireBody kind) {
        Path wire = logs.resolve("wire");
        String sent = text(wire.resolve(kind.requestFile(stamp)));
        String received = text(wire.resolve(kind.responseFile(stamp)));
        assertFalse(sent.isEmpty(), "the redacted request dump is not empty");
        assertFalse(received.isEmpty(), "the raw response dump is not empty");
        assertFalse(sent.contains(ProxyHarness.SECRET), "and the request dump never holds the secret");
    }

    @SneakyThrows
    @Justification(
        "Files.readString rejects a framed dump, which is not valid UTF-8, and the lenient decode is the point"
    )
    @SuppressWarnings(
        "ReadWriteStringCanBeUsed"
    )
    public static String text(Path dump) {
        return new String(Files.readAllBytes(dump), StandardCharsets.UTF_8);
    }

    private static boolean hasLine(String audit, CharSequence kind, CharSequence endpoint) {
        return audit.lines().anyMatch(line -> line.contains(kind) && line.contains(endpoint));
    }

    public static String stampFrom(String audit) {
        return audit.lines()
            .filter(line -> line.contains(REQUEST))
            .map(line -> line.substring(line.indexOf('[') + 1, line.indexOf(']')))
            .findFirst()
            .orElse("");
    }

    @SneakyThrows
    private static List<String> dumpNames(Path logs) {
        try (Stream<Path> files = Files.list(logs.resolve("wire"))) {
            return files.map(Path::getFileName).map(Path::toString).sorted().toList();
        }
    }

    @SneakyThrows
    public static String audit(Path logs) {
        return Files.readString(logs.resolve("audit.log"));
    }
}
