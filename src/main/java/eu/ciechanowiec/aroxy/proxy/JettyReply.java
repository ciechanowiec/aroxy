package eu.ciechanowiec.aroxy.proxy;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import lombok.experimental.UtilityClass;
import org.eclipse.jetty.io.Content;
import org.eclipse.jetty.server.Response;
import org.json.JSONObject;

/**
 * Writes a reply through the Jetty listeners that Cursor and GitHub Copilot use.
 */
@UtilityClass
public final class JettyReply {

    /**
     * Sets the status and the copied upstream headers of a reply before its body is written.
     *
     * @param response the Jetty response to prepare
     * @param status   the HTTP status to answer with
     * @param headers  the upstream headers, copied through {@link ResponseHeaderCopier}
     * @param length   the body length to declare, or a negative value to declare none
     */
    public static void prepare(
        Response response, int status, Map<String, List<String>> headers, int length
    ) {
        response.setStatus(status);
        ResponseHeaderCopier.copy(headers, response.getHeaders());
        if (length >= 0) {
            response.getHeaders().put("Content-Length", length);
        }
    }

    /**
     * Writes a whole body to the response and closes it.
     *
     * @param response the sink to write to
     * @param body     the bytes of the body
     * @throws IOException if the client cannot be written to
     */
    public static void write(Content.Sink response, byte[] body) throws IOException {
        try (OutputStream output = Content.Sink.asOutputStream(response)) {
            output.write(body);
        }
    }

    /**
     * Answers with a JSON error, unless the response has already been committed.
     *
     * @param response the Jetty response to answer on
     * @param status   the HTTP status to answer with
     * @param message  the error message the JSON body carries
     */
    public static void reject(Response response, int status, String message) {
        if (response.isCommitted()) {
            return;
        }
        byte[] body = new JSONObject().put("type", "error").put("message", message)
            .toString().getBytes(StandardCharsets.UTF_8);
        response.setStatus(status);
        response.getHeaders().put("Content-Type", "application/json");
        response.getHeaders().put("Content-Length", body.length);
        try {
            write(response, body);
        } catch (IOException _) {
            // The client may already be gone.
        }
    }
}
