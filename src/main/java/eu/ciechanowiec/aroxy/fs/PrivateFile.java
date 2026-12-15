package eu.ciechanowiec.aroxy.fs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import lombok.experimental.UtilityClass;

/**
 * Writes a file that holds private material owner-only and atomically. The content goes to a temporary file
 * beside the target, which {@link Files#createTempFile(Path, String, String, java.nio.file.attribute.FileAttribute[])}
 * creates owner-only ({@code 0600}) on a POSIX filesystem, and that file then replaces the target in one move. A
 * reader therefore sees the old content or the new, never a part of either, and the target never holds private
 * material under a wider mode, whatever mode an earlier copy of it had.
 *
 * <p>{@link RestrictedDir} keeps the state directory private as a whole. This class is for the files whose
 * content is a secret in itself, so that their own mode does not depend on the directory around them.
 */
@UtilityClass
public final class PrivateFile {

    private static final String PREFIX = ".private-";
    private static final String SUFFIX = ".tmp";

    /**
     * Replaces the content of {@code file} with {@code content}, owner-only and atomically.
     *
     * @param file    the file to write, created when absent
     * @param content the complete new content
     * @throws IOException if the content cannot be written or moved into place
     */
    public static void write(Path file, byte[] content) throws IOException {
        Path directory = Objects.requireNonNull(file.toAbsolutePath().getParent(), "a file has a directory");
        Path temporary = Files.createTempFile(directory, PREFIX, SUFFIX);
        try {
            Files.write(temporary, content);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
