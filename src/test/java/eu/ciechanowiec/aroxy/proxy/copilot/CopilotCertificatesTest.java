package eu.ciechanowiec.aroxy.proxy.copilot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.Key;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.Set;
import lombok.SneakyThrows;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Verifies persistent authority reuse and exact-host leaf issuance.
 */
class CopilotCertificatesTest {

    private static final String HOST = "api.business.githubcopilot.com";
    private static final String AUTHORITY = "aroxy-authority";
    private static final String STORE = "copilot-ca.p12";
    private static final String SECRET = "copilot-ca.secret";
    private static final String LEGACY_PASSWORD = "local-aroxy";
    private static final Set<PosixFilePermission> OWNER_ONLY = PosixFilePermissions.fromString("rw-------");

    @TempDir
    private Path base;

    @Test
    @SneakyThrows
    void createsThePrivateStoreAndPublicAuthority() {
        CopilotCertificates.open(this.base).ensure(HOST);
        assertTrue(Files.isRegularFile(this.base.resolve(STORE)));
        assertTrue(Files.readString(this.base.resolve("copilot-ca.pem")).contains("BEGIN CERTIFICATE"));
    }

    @Test
    @SneakyThrows
    void issuesAnExactHostCertificateAndReusesIt() {
        KeyStore firstStore = CopilotCertificates.open(this.base).ensure(HOST);
        X509Certificate first = (X509Certificate) firstStore.getCertificate(HOST);
        KeyStore reopened = CopilotCertificates.open(this.base).ensure(HOST);
        X509Certificate second = (X509Certificate) reopened.getCertificate(HOST);
        assertEquals(first.getSerialNumber(), second.getSerialNumber());
        assertTrue(first.getSubjectAlternativeNames().stream().anyMatch(name -> name.contains(HOST)));
        assertTrue(first.getExtendedKeyUsage().contains(KeyPurposeId.id_kp_serverAuth.getId()));
        first.verify(reopened.getCertificate(AUTHORITY).getPublicKey());
    }

    @Test
    @SneakyThrows
    void replacesALeafWithoutServerAuthenticationUsage() {
        CopilotCertificates certificates = CopilotCertificates.open(this.base);
        char[] password = certificates.password().toCharArray();
        KeyStore store = certificates.ensure(HOST);
        Certificate authority = store.getCertificate(AUTHORITY);
        Key authorityKey = store.getKey(AUTHORITY, password);
        store.setKeyEntry(HOST, authorityKey, password, new Certificate[] {authority});
        try (OutputStream output = Files.newOutputStream(this.base.resolve(STORE))) {
            store.store(output, password);
        }
        X509Certificate migrated = (X509Certificate) CopilotCertificates.open(this.base)
            .ensure(HOST)
            .getCertificate(HOST);
        assertNotEquals(((X509Certificate) authority).getSerialNumber(), migrated.getSerialNumber());
        assertTrue(migrated.getExtendedKeyUsage().contains(KeyPurposeId.id_kp_serverAuth.getId()));
    }

    @Test
    @SneakyThrows
    void restoresThePublicAuthorityFromThePrivateStore() {
        CopilotCertificates.open(this.base);
        Path authority = this.base.resolve("copilot-ca.pem");
        Files.delete(authority);
        CopilotCertificates.open(this.base);
        assertTrue(Files.readString(authority).contains("BEGIN CERTIFICATE"));
    }

    @Test
    @SneakyThrows
    void reportsAnUnreadablePrivateStoreAsAnIoFailure() {
        Files.writeString(this.base.resolve(STORE), "not a key store");
        assertThrows(UncheckedIOException.class, () -> CopilotCertificates.open(this.base));
    }

    @Test
    @SneakyThrows
    void keepsTheStoreAndItsSecretOwnerOnly() {
        CopilotCertificates.open(this.base).ensure(HOST);
        assertEquals(OWNER_ONLY, Files.getPosixFilePermissions(this.base.resolve(STORE)));
        assertEquals(OWNER_ONLY, Files.getPosixFilePermissions(this.base.resolve(SECRET)));
    }

    @Test
    @SneakyThrows
    void givesEachInstallationItsOwnSecret(@TempDir Path other) {
        String first = CopilotCertificates.open(this.base).password();
        String second = CopilotCertificates.open(other).password();
        assertNotEquals(first, second, "two installations never share a password");
        assertNotEquals(LEGACY_PASSWORD, first, "no store is written under the fixed password");
        assertEquals(first, CopilotCertificates.open(this.base).password(), "a reopened store keeps its secret");
    }

    @Test
    @SneakyThrows
    void movesAStoreUnderTheFixedPasswordOntoTheSecret() {
        X509Certificate authority = this.storeUnderTheFixedPassword();
        Files.delete(this.base.resolve(SECRET));
        this.assertMovedOntoTheSecret(authority);
    }

    @Test
    @SneakyThrows
    void movesAStoreLeftUnderTheFixedPasswordBesideItsSecret() {
        X509Certificate authority = this.storeUnderTheFixedPassword();
        this.assertMovedOntoTheSecret(authority);
    }

    // An earlier release wrote the store under one fixed password, and this rewrites the current one that way.
    @SneakyThrows
    private X509Certificate storeUnderTheFixedPassword() {
        CopilotCertificates certificates = CopilotCertificates.open(this.base);
        char[] password = certificates.password().toCharArray();
        char[] legacy = LEGACY_PASSWORD.toCharArray();
        KeyStore store = certificates.ensure(HOST);
        for (String alias : Collections.list(store.aliases())) {
            store.setKeyEntry(alias, store.getKey(alias, password), legacy, store.getCertificateChain(alias));
        }
        try (OutputStream output = Files.newOutputStream(this.base.resolve(STORE))) {
            store.store(output, legacy);
        }
        return (X509Certificate) store.getCertificate(AUTHORITY);
    }

    @SneakyThrows
    private void assertMovedOntoTheSecret(X509Certificate authority) {
        CopilotCertificates reopened = CopilotCertificates.open(this.base);
        KeyStore store = reopened.ensure(HOST);
        X509Certificate kept = (X509Certificate) store.getCertificate(AUTHORITY);
        assertEquals(authority.getSerialNumber(), kept.getSerialNumber(), "the trusted authority survives");
        assertNotEquals(LEGACY_PASSWORD, reopened.password());
        KeyStore saved = KeyStore.getInstance("PKCS12");
        try (InputStream input = Files.newInputStream(this.base.resolve(STORE))) {
            saved.load(input, reopened.password().toCharArray());
        }
        assertEquals(kept, saved.getCertificate(AUTHORITY), "the store on disk now opens with the secret");
    }
}
