package eu.ciechanowiec.aroxy.proxy;

import eu.ciechanowiec.aroxy.obfuscation.Obfuscator;
import eu.ciechanowiec.aroxy.obfuscation.Reversal;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;
import org.jspecify.annotations.Nullable;

/**
 * Restores known aroxy tokens inside JSON string values while retaining valid JSON escaping.
 */
public final class JsonReversal {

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
        Object restored = this.transform(value);
        return new Reversal(JSONObject.valueToString(restored), this.count.get());
    }

    private Object transform(@Nullable Object value) {
        return switch (value) {
            case null -> JSONObject.NULL;
            case JSONObject object -> this.object(object);
            case JSONArray array -> this.array(array);
            case String text -> this.text(text);
            default -> value;
        };
    }

    private JSONObject object(JSONObject object) {
        for (String key : object.keySet()) {
            object.put(key, this.transform(object.get(key)));
        }
        return object;
    }

    private JSONArray array(JSONArray array) {
        for (int index = 0; index < array.length(); index++) {
            array.put(index, this.transform(array.get(index)));
        }
        return array;
    }

    private String text(String text) {
        Reversal reversal = this.obfuscator.restore(text);
        this.count.addAndGet(reversal.count());
        return reversal.text();
    }
}
