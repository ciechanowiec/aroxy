package eu.ciechanowiec.aroxy.proxy.copilot;

import eu.ciechanowiec.aroxy.fs.PrivateFile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import lombok.experimental.UtilityClass;

/**
 * The password of the key store that holds the Copilot certificate authority: a random secret made once per
 * installation and kept owner-only beside the store. No two installations share it, and none is written in the
 * source, so a copy of one installation's store is not opened by reading this code.
 */
@UtilityClass
final class AuthoritySecret {

    private static final String FILE = "copilot-ca.secret";
    private static final int RANDOM_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * The installation's secret, made and stored on first use.
     *
     * @param stateDirectory the owner-only aroxy state directory
     * @return the secret that protects the key store
     * @throws IOException if the secret cannot be read or stored
     */
    static String of(Path stateDirectory) throws IOException {
        Path file = stateDirectory.resolve(FILE);
        return Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.US_ASCII).strip() : created(file);
    }

    private static String created(Path file) throws IOException {
        byte[] random = new byte[RANDOM_BYTES];
        RANDOM.nextBytes(random);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        PrivateFile.write(file, secret.getBytes(StandardCharsets.US_ASCII));
        return secret;
    }
}
