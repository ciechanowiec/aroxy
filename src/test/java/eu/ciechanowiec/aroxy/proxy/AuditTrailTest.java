package eu.ciechanowiec.aroxy.proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import lombok.SneakyThrows;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Every transformed request leaves a trail: a request line naming what was replaced, a response line
 * naming how much was restored, and the two wire dumps those lines point at. That trail is what the
 * documentation tells a user to read as proof, so a path that quietly stops writing it is a defect
 * even though every response still looks correct.
 *
 * <p>The stamp is checked as well as the lines, because it is what joins an audit entry to its dumps.
 * A trail whose parts cannot be matched to each other proves nothing.
 */
class AuditTrailTest {

    private static final String RESPONSE = "RESPONSE";
    private static final String TOKEN = "<<PII:AWS_KEY:1>>";
    /*
     * An SSE event ends with a blank line. Written as a field rather than inside a test, because the
     * empty-line rule is scoped to method bodies while the formatter insists on a text block and Qodana
     * insists the newline in one be real, and a field satisfies all three.
     */
    private static final String TOKEN_EVENT = """
        data: {"type":"content_block_delta","delta":\
        {"type":"text_delta","text":"<<PII:AWS_KEY:1>>"}}

        """;
    private static final String PARTIAL_EVENT = """
        data: {"type":"content_block_delta","delta":\
        {"type":"text_delta","text":"tail <<PII:AWS_"}}

        """;

    @Test
    @SneakyThrows
    void theBufferedPathRecordsItsRequestResponseAndDumps(@TempDir Path logs) {
        FakeUpstream upstream = new FakeUpstream(CannedReply.json("{\"answer\":\"ok\"}"));
        ProxyHarness harness = new ProxyHarness(upstream, logs);
        try {
            HttpResponse<String> ignored = Http.post(
                harness.base(), Http.MESSAGES, "{\"q\":\"" + ProxyHarness.SECRET + "\"}"
            );
            assertEquals(Http.OK, ignored.statusCode());
        } finally {
            harness.stop();
        }
        AuditTrail.assertTrail(logs, Http.MESSAGES, WireBody.TEXT);
    }

    @Test
    @SneakyThrows
    void theStreamedPathRecordsItsResponseLine(@TempDir Path logs) {
        FakeUpstream upstream = new FakeUpstream(CannedReply.sse(TOKEN_EVENT));
        ProxyHarness harness = new ProxyHarness(upstream, logs);
        try {
            Http.post(harness.base(), Http.MESSAGES, "{\"q\":\"" + ProxyHarness.SECRET + "\"}");
        } finally {
            harness.stop();
        }
        String audit = AuditTrail.audit(logs);
        assertTrue(audit.contains(RESPONSE), "a streamed reply is recorded too: " + audit);
        assertTrue(audit.contains("(stream)"), "and is recorded as streamed");
        String stamp = AuditTrail.stampFrom(audit);
        String dumped = Files.readString(
            logs.resolve("wire").resolve(stamp + "-raw-response.txt")
        );
        assertTrue(
            dumped.contains(TOKEN),
            "the streamed bytes are captured as they pass, not lost to the transformer: " + dumped
        );
    }

    // A stream can stop while the transformer still holds a partial token. Ending the transform is what
    // releases it, and without that the agent silently loses the tail of the reply.
    @Test
    @SneakyThrows
    void aStreamEndingMidTokenStillDeliversItsTail(@TempDir Path logs) {
        FakeUpstream upstream = new FakeUpstream(CannedReply.sse(PARTIAL_EVENT));
        String body = reply(new ProxyHarness(upstream, logs));
        assertTrue(body.contains("tail "), body);
        assertTrue(
            body.contains("<<PII:AWS_"),
            "the held partial is released when the stream ends: " + body
        );
    }

    @SneakyThrows
    private static String reply(ProxyHarness harness) {
        try {
            return Http.post(
                harness.base(), Http.MESSAGES, "{\"q\":\"" + ProxyHarness.SECRET + "\"}"
            ).body();
        } finally {
            harness.stop();
        }
    }
}
