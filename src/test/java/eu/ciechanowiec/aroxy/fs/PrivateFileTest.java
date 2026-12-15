package eu.ciechanowiec.aroxy.fs;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import lombok.SneakyThrows;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A private file is written whole and owner-only, whatever mode an earlier copy had.
 */
class PrivateFileTest {

    private static final Set<PosixFilePermission> OWNER_ONLY = PosixFilePermissions.fromString("rw-------");

    @TempDir
    private Path directory;

    @Test
    @SneakyThrows
    void writesTheContentOwnerOnly() {
        Path file = this.directory.resolve("secret");
        PrivateFile.write(file, "first".getBytes(StandardCharsets.US_ASCII));
        assertEquals("first", Files.readString(file, StandardCharsets.US_ASCII));
        assertEquals(OWNER_ONLY, Files.getPosixFilePermissions(file));
    }

    @Test
    @SneakyThrows
    void replacesAReadableCopyAndLeavesNoTemporaryFile() {
        Path file = this.directory.resolve("secret");
        Files.writeString(file, "old", StandardCharsets.US_ASCII);
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));
        PrivateFile.write(file, "new".getBytes(StandardCharsets.US_ASCII));
        assertEquals("new", Files.readString(file, StandardCharsets.US_ASCII));
        assertEquals(OWNER_ONLY, Files.getPosixFilePermissions(file), "the readable copy is replaced");
        try (Stream<Path> entries = Files.list(this.directory)) {
            assertEquals(List.of(file), entries.toList(), "only the target remains");
        }
    }
}
