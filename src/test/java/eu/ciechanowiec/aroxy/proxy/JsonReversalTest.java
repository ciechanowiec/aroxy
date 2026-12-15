package eu.ciechanowiec.aroxy.proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;

import eu.ciechanowiec.aroxy.obfuscation.Obfuscator;
import eu.ciechanowiec.aroxy.obfuscation.Respelling;
import eu.ciechanowiec.aroxy.obfuscation.Reversal;
import eu.ciechanowiec.aroxy.obfuscation.RuleCompiler;
import eu.ciechanowiec.aroxy.obfuscation.RuleKind;
import eu.ciechanowiec.aroxy.obfuscation.RuleSpec;
import eu.ciechanowiec.aroxy.obfuscation.Vault;
import java.util.List;
import java.util.Optional;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/**
 * Pins how a buffered response body is restored. GitHub's Copilot gateway escapes the angle brackets of
 * every token the model echoes, so a token is only found once the JSON is decoded, and the value it
 * restores is escaped again on the way out. The configured value carries a quotation mark and a
 * backslash because writing such a value into raw JSON text is what would break the document.
 */
class JsonReversalTest {

    private static final String VALUE = "C:\\acme \"prod\"";

    @Test
    void restoresATokenWhoseAngleBracketsArriveEscaped() {
        Obfuscator obfuscator = obfuscator();
        String token = obfuscator.obfuscate(VALUE).text();
        String body = escapedBrackets(new JSONObject().put("path", token).toString());
        Reversal reversal = new JsonReversal(obfuscator).applyText(body);
        assertEquals(VALUE, new JSONObject(reversal.text()).getString("path"), reversal.text());
        assertEquals(1, reversal.count(), "the restored token is counted");
    }

    @Test
    void leavesABodyWithoutATokenByteForByte() {
        String body = "{\"b\":1,   \"a\":\"\\u003cdiv\\u003e\"}";
        assertEquals(body, new JsonReversal(obfuscator()).applyText(body).text(), "nothing is reserialized");
    }

    @Test
    void restoresTextThatIsNotOneJsonDocumentAsItStands() {
        Obfuscator obfuscator = obfuscator();
        String token = obfuscator.obfuscate(VALUE).text();
        assertEquals(
            "plain " + VALUE, new JsonReversal(obfuscator).applyText("plain " + token).text(),
            "plain text is restored in place"
        );
        assertEquals(
            "{} then " + VALUE, new JsonReversal(obfuscator).applyText("{} then " + token).text(),
            "a document followed by more text is not one document, so it is restored in place"
        );
        assertEquals(
            "[\"" + VALUE, new JsonReversal(obfuscator).applyText("[\"" + token).text(),
            "malformed JSON is restored in place rather than rejected"
        );
    }

    private static String escapedBrackets(String json) {
        return json.replace("<", "\\u003c").replace(">", "\\u003e");
    }

    private static Obfuscator obfuscator() {
        RuleSpec spec = new RuleSpec(
            "path", RuleKind.LITERAL, "PATH", VALUE, "", false, new Respelling(false, false)
        );
        return new Obfuscator(List.of(RuleCompiler.compile(spec)), new Vault(Optional.empty()));
    }
}
