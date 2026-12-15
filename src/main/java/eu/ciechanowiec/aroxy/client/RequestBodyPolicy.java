package eu.ciechanowiec.aroxy.client;

import java.util.Set;

/**
 * How a client's request body can be safely obfuscated. Plain-text mode scans the complete body.
 * JSON mode scans string values independently and leaves the named opaque field values unchanged,
 * which is required for a signed, encrypted, or binary protocol value.
 *
 * <p>An opaque name comes in three forms. A bare {@code field} is opaque wherever it occurs, which is
 * what a name unique to the protocol needs. A qualified {@code parent.field} is opaque only where the
 * field sits in an object reached under that parent, which is what a name the protocol shares with
 * ordinary content needs: an attachment's bytes travel under {@code data}, and so does a parameter
 * named {@code data} of a tool the agent declares, whose description is prose the rules must still
 * scan. A root-anchored {@code $.key.field} is opaque only where the field sits in an object reached
 * under that top-level key of the body, which is what a parent name the protocol reuses deeper down
 * needs: a Responses item's {@code id} sits under the top-level {@code input}, and so do the arguments
 * of a Messages {@code tool_use} block, nested under a key {@code input} of their own.
 *
 * @param json         whether the request body is structured JSON
 * @param opaqueFields the field names, bare, {@code parent.field}-qualified, or {@code $.key.field}
 *                     root-anchored, whose values must never be transformed
 */
public record RequestBodyPolicy(boolean json, Set<String> opaqueFields) {

    private static final char QUALIFIER = '.';
    private static final String ROOT_ANCHOR = "$.";

    public RequestBodyPolicy {
        opaqueFields = Set.copyOf(opaqueFields);
    }

    /**
     * A body that can be scanned as one text value.
     *
     * @return the plain-text policy
     */
    public static RequestBodyPolicy text() {
        return new RequestBodyPolicy(false, Set.of());
    }

    /**
     * A JSON body with protocol fields that must remain opaque.
     *
     * @param fields the field names to exclude from obfuscation, each bare, {@code parent.field}, or
     *               {@code $.key.field}
     * @return the structured JSON policy
     */
    public static RequestBodyPolicy jsonExcept(Set<String> fields) {
        return new RequestBodyPolicy(true, fields);
    }

    /**
     * The parent name under which the members of a top-level key are reached, so that a root-anchored
     * name can tell that key from the same key deeper in the body.
     *
     * @param key a key of the body's root object
     * @return the root-anchored parent name
     */
    public static String topLevel(String key) {
        return ROOT_ANCHOR + key;
    }

    /**
     * Whether a field's value is protocol-opaque at the place it was reached.
     *
     * @param parent the key of the object the field sits in, root-anchored through
     *               {@link #topLevel(String)} for a top-level key, and empty at the root of the body
     * @param field  the name of the field being considered
     * @return whether the value must be forwarded exactly as it arrived
     */
    public boolean opaque(String parent, String field) {
        return this.opaqueFields.contains(field)
            || this.opaqueFields.contains(parent + QUALIFIER + field);
    }

    @Override
    public Set<String> opaqueFields() {
        return Set.copyOf(this.opaqueFields);
    }
}
