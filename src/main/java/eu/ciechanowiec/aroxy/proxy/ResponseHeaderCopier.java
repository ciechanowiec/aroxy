package eu.ciechanowiec.aroxy.proxy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.eclipse.jetty.http.HttpFields;

/**
 * Copies the upstream response headers onto the downstream exchange, dropping the headers this proxy
 * manages itself or that the body transform invalidates ({@code transfer-encoding},
 * {@code content-length}, {@code connection}, {@code keep-alive}, {@code content-encoding}) and the
 * HTTP/2 pseudo-headers (names starting with {@code :}).
 */
@UtilityClass
public final class ResponseHeaderCopier {

    private static final Set<String> DROPPED = Set.of(
        "transfer-encoding", "content-length", "connection", "keep-alive", "content-encoding"
    );

    /**
     * Copies the upstream headers onto a header map, dropping the ones this proxy manages itself.
     *
     * @param from the upstream response headers
     * @param to   the downstream header map
     */
    public static void copy(Map<String, List<String>> from, Map<String, List<String>> to) {
        from.forEach((name, values) -> copyOne(name, values, to));
    }

    /**
     * Copies the upstream headers onto Jetty's response fields, dropping the ones this proxy manages itself.
     *
     * @param from the upstream response headers
     * @param to   the downstream Jetty response fields
     */
    public static void copy(Map<String, List<String>> from, HttpFields.Mutable to) {
        from.forEach(
            (name, values) -> {
                if (isCopyable(name)) {
                    values.forEach(value -> to.add(name, value));
                }
            }
        );
    }

    private static void copyOne(String name, List<String> values, Map<String, List<String>> to) {
        if (isCopyable(name)) {
            to.put(name, new ArrayList<>(values));
        }
    }

    private static boolean isCopyable(String name) {
        return !isPseudo(name) && !DROPPED.contains(name.toLowerCase(Locale.ROOT));
    }

    private static boolean isPseudo(String name) {
        return name.startsWith(":");
    }
}
