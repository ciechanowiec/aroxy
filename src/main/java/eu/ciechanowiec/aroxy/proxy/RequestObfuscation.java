package eu.ciechanowiec.aroxy.proxy;

import eu.ciechanowiec.aroxy.client.RequestBodyPolicy;
import eu.ciechanowiec.aroxy.obfuscation.ObfuscationMatch;
import eu.ciechanowiec.aroxy.obfuscation.ObfuscationResult;
import eu.ciechanowiec.aroxy.obfuscation.Obfuscator;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.jspecify.annotations.Nullable;

/**
 * Applies an agent profile's body policy without touching opaque protocol values.
 */
public final class RequestObfuscation {

    // The body itself sits under no key, so nothing qualified can match at the root.
    private static final String ROOT = "";

    private final RequestBodyPolicy policy;
    private final Obfuscator obfuscator;
    private final List<ObfuscationMatch> matches;

    /**
     * Obfuscates request bodies under the given policy.
     *
     * @param policy     the profile's request body policy, naming the opaque protocol fields
     * @param obfuscator the obfuscator that replaces sensitive values with tokens
     */
    public RequestObfuscation(RequestBodyPolicy policy, Obfuscator obfuscator) {
        this.policy = policy;
        this.obfuscator = obfuscator;
        this.matches = new ArrayList<>();
    }

    /**
     * Obfuscates one request body, leaving the fields the policy declares opaque untouched.
     *
     * @param body the request body
     * @return the obfuscated body and the matches it replaced
     */
    public ObfuscationResult apply(String body) {
        if (!this.policy.json()) {
            return this.obfuscator.obfuscate(body);
        }
        Object transformed = this.transform(parse(body), ROOT);
        return new ObfuscationResult(JSONObject.valueToString(transformed), this.matches);
    }

    private static Object parse(String body) {
        JSONTokener tokens = new JSONTokener(body);
        Object value = tokens.nextValue();
        if (tokens.nextClean() != 0) {
            throw new JSONException("Unexpected content after the JSON value");
        }
        return value;
    }

    private Object transform(@Nullable Object value, String parent) {
        return switch (value) {
            case null -> JSONObject.NULL;
            case JSONObject object -> {
                this.transformObject(object, parent);
                yield object;
            }
            case JSONArray array -> {
                this.transformArray(array, parent);
                yield array;
            }
            case String text -> this.transformText(text);
            default -> value;
        };
    }

    private void transformObject(JSONObject object, String parent) {
        for (String key : object.keySet()) {
            object.put(key, this.transformMember(parent, key, object.get(key)));
        }
    }

    private Object transformMember(String parent, String key, Object value) {
        if (this.policy.opaque(parent, key)) {
            return value;
        }
        return this.transform(value, parent.isEmpty() ? RequestBodyPolicy.topLevel(key) : key);
    }

    // An array carries the key of the object that holds it, so a block reached through
    // "content": [...] is qualified by "content" rather than by the array step in between.
    private void transformArray(JSONArray array, String parent) {
        for (int index = 0; index < array.length(); index++) {
            array.put(index, this.transform(array.get(index), parent));
        }
    }

    private String transformText(String text) {
        ObfuscationResult result = this.obfuscator.obfuscate(text);
        this.matches.addAll(result.matches());
        return result.text();
    }
}
