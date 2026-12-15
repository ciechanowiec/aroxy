package eu.ciechanowiec.aroxy.proxy.copilot;

import eu.ciechanowiec.airness.Justification;
import eu.ciechanowiec.aroxy.fs.PrivateFile;
import eu.ciechanowiec.aroxy.fs.RestrictedDir;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.UnrecoverableKeyException;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.operator.OperatorCreationException;

/**
 * Persistent private certificate authority for Copilot's process-local HTTPS interception. The root
 * is generated once under the owner-only aroxy state directory. Exact-host leaf certificates are
 * added on demand, which covers GitHub's dynamically selected Individual, Business, Enterprise, and
 * data-residency endpoints without granting trust to an unrelated hostname.
 *
 * <p>The key store is protected by the installation's own {@link AuthoritySecret} and written owner-only and
 * atomically through {@link PrivateFile}. A store an earlier release protected with its fixed password is moved
 * onto the secret the first time it is opened, keeping the same authority, so the trust a Copilot CLI already
 * places in {@code copilot-ca.pem} survives the upgrade.
 */
final class CopilotCertificates {

    private static final String STORE_TYPE = "PKCS12";
    private static final String AUTHORITY_ALIAS = "aroxy-authority";
    private static final String AUTHORITY_FILE = "copilot-ca.pem";
    private static final String KEY_STORE_FILE = "copilot-ca.p12";
    /**
     * The fixed password every store had before each installation got its own secret. It is read only to move
     * such a store onto that secret, and no store is ever written with it again.
     */
    private static final String LEGACY_PASSWORD = "local-aroxy";
    private static final int PEM_LINE_LENGTH = 64;
    private final Path stateDirectory;
    private final KeyStore store;
    private final ReentrantLock lock;
    private final String password;

    private CopilotCertificates(Path stateDirectory, KeyStore store, String password) {
        this.stateDirectory = stateDirectory;
        this.store = store;
        this.lock = new ReentrantLock();
        this.password = password;
    }

    static CopilotCertificates open(Path stateDirectory) {
        try {
            RestrictedDir.create(stateDirectory);
            String password = AuthoritySecret.of(stateDirectory);
            createAuthorityIfAbsent(stateDirectory, password);
            return new CopilotCertificates(stateDirectory, load(stateDirectory, password), password);
        } catch (IOException | GeneralSecurityException | OperatorCreationException exception) {
            throw new UncheckedIOException("Could not prepare the Copilot certificate authority", asIo(exception));
        }
    }

    /**
     * The password of the key store and of every key in it, which Jetty needs to read the leaf it serves.
     *
     * @return the installation's secret
     */
    String password() {
        return this.password;
    }

    KeyStore ensure(String host) {
        this.lock.lock();
        try {
            if (this.needsIssue(host)) {
                this.issue(host);
            }
            return this.store;
        } catch (GeneralSecurityException | IOException | OperatorCreationException exception) {
            throw new UncheckedIOException("Could not issue a Copilot certificate for " + host, asIo(exception));
        } finally {
            this.lock.unlock();
        }
    }

    @Justification(
        "the key-store boundary intentionally exposes its common checked security abstraction"
    )
    @SuppressWarnings(
        "OverlyBroadThrowsClause"
    )
    private boolean needsIssue(String host) throws GeneralSecurityException {
        if (!this.store.containsAlias(host)) {
            return true;
        }
        X509Certificate certificate = (X509Certificate) this.store.getCertificate(host);
        List<String> usage = Optional.ofNullable(certificate.getExtendedKeyUsage()).orElse(List.of());
        return !usage.contains(KeyPurposeId.id_kp_serverAuth.getId());
    }

    private static void createAuthorityIfAbsent(
        Path stateDirectory, String password
    ) throws IOException, GeneralSecurityException, OperatorCreationException {
        if (Files.notExists(keyStore(stateDirectory))) {
            createAuthority(stateDirectory, password);
        }
        if (Files.notExists(authority(stateDirectory))) {
            writeAuthority(stateDirectory, load(stateDirectory, password));
        }
    }

    @Justification(
        "the key-store boundary intentionally exposes its common checked security abstraction"
    )
    @SuppressWarnings(
        "OverlyBroadThrowsClause"
    )
    private static void createAuthority(
        Path stateDirectory, String password
    ) throws IOException, GeneralSecurityException, OperatorCreationException {
        KeyStore created = KeyStore.getInstance(STORE_TYPE);
        created.load(null, password.toCharArray());
        CertificateMaterial authority = CopilotCertificateFactory.authority();
        created.setKeyEntry(
            AUTHORITY_ALIAS, authority.signer(), password.toCharArray(),
            new Certificate[] {authority.certificate()}
        );
        save(stateDirectory, created, password);
        writeAuthority(stateDirectory, created);
    }

    /**
     * Reads the store with the installation's secret, or moves a store an earlier release wrote onto it. A store
     * can still be under the fixed password after the secret exists, when the process that made the secret
     * stopped before it saved the store again, so the move is decided by the store and not by the secret file.
     */
    private static KeyStore load(Path stateDirectory, String password) throws IOException, GeneralSecurityException {
        try {
            return read(stateDirectory, password, password);
        } catch (IOException exception) {
            return migrated(stateDirectory, password, exception);
        }
    }

    private static KeyStore migrated(
        Path stateDirectory, String password, IOException failure
    ) throws IOException, GeneralSecurityException {
        if (!(failure.getCause() instanceof UnrecoverableKeyException)) {
            throw failure;
        }
        KeyStore legacy = read(stateDirectory, LEGACY_PASSWORD, password);
        save(stateDirectory, legacy, password);
        return legacy;
    }

    // Each key of a PKCS12 store carries its own password, so every key is set again under the new one.
    private static void reprotect(
        KeyStore store, String from, String to
    ) throws KeyStoreException, NoSuchAlgorithmException, UnrecoverableKeyException {
        if (from.equals(to)) {
            return;
        }
        for (String alias : Collections.list(store.aliases())) {
            Key key = store.getKey(alias, from.toCharArray());
            store.setKeyEntry(alias, key, to.toCharArray(), store.getCertificateChain(alias));
        }
    }

    /**
     * Reads the store under {@code storePassword} and holds its keys under {@code keyPassword}, which differ only
     * while a store written under the fixed password is moved onto the installation's secret.
     */
    @Justification(
        "the key-store boundary intentionally exposes its common checked security abstraction"
    )
    @SuppressWarnings(
        "OverlyBroadThrowsClause"
    )
    private static KeyStore read(
        Path stateDirectory, String storePassword, String keyPassword
    ) throws IOException, GeneralSecurityException {
        KeyStore loaded = KeyStore.getInstance(STORE_TYPE);
        try (InputStream input = Files.newInputStream(keyStore(stateDirectory))) {
            loaded.load(input, storePassword.toCharArray());
        }
        reprotect(loaded, storePassword, keyPassword);
        return loaded;
    }

    @Justification(
        "the key-store boundary intentionally exposes its common checked security abstraction"
    )
    @SuppressWarnings(
        "OverlyBroadThrowsClause"
    )
    private void issue(String host) throws IOException, GeneralSecurityException, OperatorCreationException {
        X509Certificate issuer = (X509Certificate) this.store.getCertificate(AUTHORITY_ALIAS);
        PrivateKey issuerKey = (PrivateKey) this.store.getKey(AUTHORITY_ALIAS, this.password.toCharArray());
        CertificateMaterial leaf = CopilotCertificateFactory.leaf(host, issuer, issuerKey);
        this.store.setKeyEntry(
            host, leaf.signer(), this.password.toCharArray(), new Certificate[] {leaf.certificate(), issuer}
        );
        save(this.stateDirectory, this.store, this.password);
    }

    private static Path authority(Path stateDirectory) {
        return stateDirectory.resolve(AUTHORITY_FILE);
    }

    private static Path keyStore(Path stateDirectory) {
        return stateDirectory.resolve(KEY_STORE_FILE);
    }

    @Justification(
        "the key-store boundary intentionally exposes its common checked security abstraction"
    )
    @SuppressWarnings(
        "OverlyBroadThrowsClause"
    )
    private static void save(
        Path stateDirectory, KeyStore saved, String password
    ) throws IOException, GeneralSecurityException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        saved.store(output, password.toCharArray());
        PrivateFile.write(keyStore(stateDirectory), output.toByteArray());
    }

    @Justification(
        "the key-store boundary intentionally exposes its common checked security abstraction"
    )
    @SuppressWarnings(
        "OverlyBroadThrowsClause"
    )
    private static void writeAuthority(
        Path stateDirectory, KeyStore source
    ) throws IOException, GeneralSecurityException {
        X509Certificate certificate = (X509Certificate) source.getCertificate(AUTHORITY_ALIAS);
        String encoded = Base64.getMimeEncoder(PEM_LINE_LENGTH, new byte[] {'\n'})
            .encodeToString(certificate.getEncoded());
        String pem = "-----BEGIN CERTIFICATE-----\n" + encoded + "\n-----END CERTIFICATE-----\n";
        Files.writeString(authority(stateDirectory), pem, StandardCharsets.US_ASCII);
    }

    private static IOException asIo(Exception exception) {
        return new IOException(exception);
    }
}
