package eu.ciechanowiec.aroxy.proxy.cursor;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.eclipse.jetty.http.HttpFields;
import org.eclipse.jetty.server.Request;

/**
 * Connect-protocol primitives shared by Cursor's routed exchanges.
 */
@UtilityClass
final class CursorHttp {

    private static final int MAX_MESSAGE = 64 * 1024 * 1024;
    private static final String CONNECT_JSON = "application/connect+json";
    private static final String CONNECT_PROTO = "application/connect+proto";

    static WireFormat requireConnectContentType(Request request) {
        Optional<String> contentType = Optional.ofNullable(request.getHeaders().get("Content-Type"));
        if (contentType.filter(value -> value.contains(CONNECT_JSON)).isPresent()) {
            return WireFormat.JSON;
        }
        if (contentType.filter(value -> value.contains(CONNECT_PROTO)).isPresent()) {
            return WireFormat.PROTOBUF;
        }
        throw ConnectProtocolException.unsupportedMedia(
            "Cursor agent stream must use application/connect+json or application/connect+proto"
        );
    }

    static void requireContentType(Request request, CharSequence required, String error) {
        Optional<String> contentType = Optional.ofNullable(request.getHeaders().get("Content-Type"));
        if (contentType.filter(value -> value.contains(required)).isEmpty()) {
            throw ConnectProtocolException.unsupportedMedia(error);
        }
    }

    static void ensureUncompressed(ConnectJsonFrame frame) {
        if (frame.compressed()) {
            throw ConnectProtocolException.unsupportedMedia(
                "Compressed Connect envelopes are unsupported"
            );
        }
    }

    static byte[] bounded(InputStream input) throws IOException {
        try (input) {
            byte[] body = input.readNBytes(MAX_MESSAGE + 1);
            if (body.length > MAX_MESSAGE) {
                throw new ConnectProtocolException("Cursor protobuf payload exceeds 64 MiB");
            }
            return body;
        }
    }

    static Map<String, List<String>> headers(Request request) {
        return HttpFields.asMap(request.getHeaders());
    }

    static String pathAndQuery(Request request) {
        return request.getHttpURI().getPathQuery();
    }

    static void write(Iterable<ConnectJsonFrame> frames, OutputStream output) throws IOException {
        for (ConnectJsonFrame frame : frames) {
            frame.write(output);
        }
    }

    static String message(ConnectProtocolException exception) {
        return Objects.toString(exception.getMessage(), "Invalid Cursor Connect stream");
    }

    enum WireFormat {

        JSON,
        PROTOBUF
    }
}
