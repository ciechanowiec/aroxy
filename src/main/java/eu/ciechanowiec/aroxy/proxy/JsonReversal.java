package eu.ciechanowiec.aroxy.proxy;

import eu.ciechanowiec.aroxy.obfuscation.Obfuscator;
import eu.ciechanowiec.aroxy.obfuscation.Reversal;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.UnaryOperator;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.jspecify.annotations.Nullable;

/**
 * Restores known aroxy tokens inside JSON string values while retaining valid JSON escaping.
 *
 * <p>Tokens are restored in decoded string values, never in raw JSON text, for two reasons. A gateway
 * may escape the angle brackets of a token the model echoes: GitHub's Copilot gateway writes them as
 * their JSON Unicode escapes, which no token pattern matches in the raw text. And a restored value
 * containing a quotation mark or a backslash, such as a Windows path, would break the JSON it was
 * written into raw.
 */
public final class JsonReversal {

    /**
     * The part of every token that no gateway escapes. A text without it holds no token, so it is left
     * byte for byte as it arrived rather than parsed and serialized again.
     */
    private static final String MARKER = "PII:";
    private static final char END = 0;

    private final Obfuscator obfuscator;
    private final AtomicInteger count;

    /**
     * Reverses the tokens of the given obfuscator.
     *
     * @param obfuscator the vault-backed obfuscator whose tokens are restored
     */
    public JsonReversal(Obfuscator obfuscator) {
        this.obfuscator = obfuscator;
        this.count = new AtomicInteger();
    }

    /**
     * Restores every token inside the string values of a parsed JSON value.
     *
     * @param value the parsed JSON value
     * @return the restored JSON text and how many tokens it restored
     */
    public Reversal apply(Object value) {
        Object restored = transform(value, this::restoreValue);
        return new Reversal(JSONObject.valueToString(restored), this.count.get());
    }

    /**
     * Restores every token in a response body that may be one JSON document. A JSON object or array has
     * its string values restored after decoding. Any other text is restored as it stands.
     *
     * @param text the response body
     * @return the restored body and how many tokens it restored
     */
    public Reversal applyText(String text) {
        return new Reversal(restoreText(text, this::restoreValue), this.count.get());
    }

    /**
     * The given text with every token restored by the given function, applied to decoded string values
     * when the text is one JSON object or array and to the text itself otherwise.
     *
     * @param text        the text to restore
     * @param restoration the function restoring tokens in one plain text
     * @return the restored text, or the given text unchanged when it holds no token
     */
    static String restoreText(String text, UnaryOperator<String> restoration) {
        if (!text.contains(MARKER)) {
            return text;
        }
        return document(text)
            .map(json -> JSONObject.valueToString(transform(json, restoration)))
            .orElseGet(() -> restoration.apply(text));
    }

    private static Optional<Object> document(String text) {
        Optional<Object> parsed = Optional.empty();
        try {
            JSONTokener tokener = new JSONTokener(text);
            Object value = tokener.nextValue();
            parsed = Optional.of(value).filter(JsonReversal::structured).filter(_ -> tokener.nextClean() == END);
        } catch (JSONException _) {
            // Text that is not one JSON document is restored as plain text by the caller.
        }
        return parsed;
    }

    private static boolean structured(Object value) {
        return value instanceof JSONObject || value instanceof JSONArray;
    }

    private static Object transform(@Nullable Object value, UnaryOperator<String> restoration) {
        return switch (value) {
            case null -> JSONObject.NULL;
            case JSONObject object -> object(object, restoration);
            case JSONArray array -> array(array, restoration);
            case String text -> restoration.apply(text);
            default -> value;
        };
    }

    private static JSONObject object(JSONObject object, UnaryOperator<String> restoration) {
        for (String key : object.keySet()) {
            object.put(key, transform(object.get(key), restoration));
        }
        return object;
    }

    private static JSONArray array(JSONArray array, UnaryOperator<String> restoration) {
        for (int index = 0; index < array.length(); index++) {
            array.put(index, transform(array.get(index), restoration));
        }
        return array;
    }

    private String restoreValue(String text) {
        Reversal reversal = this.obfuscator.restore(text);
        this.count.addAndGet(reversal.count());
        return reversal.text();
    }
}
