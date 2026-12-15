package eu.ciechanowiec.aroxy.proxy.cursor;

import static org.junit.jupiter.api.Assertions.assertTrue;

import eu.ciechanowiec.aroxy.proxy.AuditTrail;
import eu.ciechanowiec.aroxy.proxy.CannedReply;
import eu.ciechanowiec.aroxy.proxy.FakeUpstream;
import eu.ciechanowiec.aroxy.proxy.Http;
import eu.ciechanowiec.aroxy.proxy.ProxyHarness;
import eu.ciechanowiec.aroxy.proxy.WireBody;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.Map;
import lombok.SneakyThrows;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Cursor's buffered method and its agent stream leave the same trail as every other client: a request
 * line, a response line, and the two wire dumps those lines point at, joined by one stamp.
 */
class CursorAuditTrailTest {

    private static final String RUN = "/agent.v1.AgentService/Run";
    private static final String APPEND = "/aiserver.v1.BidiService/BidiAppend";
    private static final String CONNECT_PROTO = "application/connect+proto";
    private static final String PROTO = "application/proto";

    @Test
    @SneakyThrows
    void theCursorBufferedMethodRecordsItsTrail(@TempDir Path logs) {
        FakeUpstream upstream = new FakeUpstream(
            new CannedReply(
                Http.OK, Map.of("Content-Type", PROTO),
                CursorWire.text(CursorWire.protobuf("acknowledged"))
            )
        );
        ProxyHarness harness = CursorHarness.start(upstream, logs);
        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(harness.base().resolve(APPEND))
                .header("Content-Type", PROTO)
                .POST(
                    HttpRequest.BodyPublishers.ofByteArray(
                        CursorWire.protobuf(CursorWire.protobuf("Ask about " + ProxyHarness.KEYWORD))
                    )
                ).build();
            send(request);
        } finally {
            harness.stop();
        }
        AuditTrail.assertTrail(logs, APPEND, WireBody.BINARY);
    }

    @Test
    @SneakyThrows
    void theCursorStreamRecordsItsTrail(@TempDir Path logs) {
        ProxyHarness harness = cursorStream(logs);
        try {
            sendStream(
                harness,
                CursorWire.concat(
                    CursorWire.frame(CursorWire.protobuf(CursorWire.protobuf(ProxyHarness.SECRET))),
                    CursorWire.framed(ConnectJsonFrame.END_STREAM, new byte[0])
                )
            );
        } finally {
            harness.stop();
        }
        AuditTrail.assertTrail(logs, RUN, WireBody.BINARY);
    }

    // A stream sends more than one envelope, and every one of them is both transformed and recorded.
    // Capturing only the first would leave the dump a partial record of what actually left the machine,
    // and matches found in a later envelope would go unaudited.
    @Test
    @SneakyThrows
    void everyEnvelopeOfAStreamIsRecorded(@TempDir Path logs) {
        ProxyHarness harness = cursorStream(logs);
        try {
            sendStream(
                harness,
                CursorWire.concat(
                    CursorWire.frame(CursorWire.protobuf(CursorWire.protobuf(ProxyHarness.SECRET))),
                    CursorWire.concat(
                        CursorWire.frame(
                            CursorWire.protobuf(CursorWire.protobuf("and " + ProxyHarness.KEYWORD))
                        ),
                        CursorWire.framed(ConnectJsonFrame.END_STREAM, new byte[0])
                    )
                )
            );
        } finally {
            harness.stop();
        }
        String audit = AuditTrail.audit(logs);
        assertTrue(audit.contains("AWS_KEY"), "the first envelope's match is audited: " + audit);
        assertTrue(audit.contains("COMPANY"), "and so is the second envelope's: " + audit);
        String dump = AuditTrail.text(
            logs.resolve("wire").resolve(WireBody.BINARY.requestFile(AuditTrail.stampFrom(audit)))
        );
        assertTrue(dump.contains("<<PII:AWS_KEY:"), "the first envelope is in the dump");
        assertTrue(dump.contains("<<PII:COMPANY:"), "and so is the second: " + dump);
    }

    // Both streaming cases stage the same upstream and post the same envelope shape, differing only in
    // what their frames carry. Staging and posting are written once so that each case reads as the
    // frames it supplies and the trail it then asserts, rather than as the plumbing around them.
    @SneakyThrows
    private static ProxyHarness cursorStream(Path logs) {
        FakeUpstream upstream = new FakeUpstream(
            CannedReply.connectProtobuf(
                CursorWire.text(CursorWire.frame(CursorWire.textDelta("hello")))
            )
        );
        return CursorHarness.start(upstream, logs);
    }

    private static void sendStream(ProxyHarness harness, byte... body) {
        send(
            HttpRequest.newBuilder()
                .uri(harness.base().resolve(RUN))
                .header("Content-Type", CONNECT_PROTO)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build()
        );
    }

    @SneakyThrows
    private static void send(HttpRequest request) {
        try (HttpClient client = HttpClient.newHttpClient()) {
            client.send(request, HttpResponse.BodyHandlers.discarding());
        }
    }
}
