package eu.ciechanowiec.aroxy.proxy;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Case-insensitive first-value lookup over a response header map, used to read {@code Content-Type}
 * without depending on the exact casing the upstream chose.
 */
@UtilityClass
public final class HeaderLookup {

    /**
     * The first value of a header, whatever the casing of its name.
     *
     * @param headers the header map to read
     * @param name    the header name, in any casing
     * @return the first value of the header, if the map holds one
     */
    public static Optional<String> first(Map<String, List<String>> headers, String name) {
        String wanted = name.toLowerCase(Locale.ROOT);
        return headers.entrySet().stream()
            .filter(entry -> matches(entry.getKey(), wanted))
            .flatMap(entry -> entry.getValue().stream())
            .findFirst();
    }

    private static boolean matches(@Nullable String key, String wanted) {
        return Optional.ofNullable(key)
            .map(name -> name.toLowerCase(Locale.ROOT))
            .filter(wanted::equals)
            .isPresent();
    }
}
