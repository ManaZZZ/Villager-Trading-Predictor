package net.manaz.vtp;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Filesystem-only helpers, independently regression tested. */
public final class StateFiles {
    private StateFiles() {}
    public static String filename(String identity, long seed) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 12) + "-" + seed + ".json";
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    /** Moves a file that cannot be read out of the way, so that the next save does not destroy it. */
    public static Path setAside(Path file) throws java.io.IOException {
        return Files.move(file, file.resolveSibling(file.getFileName() + ".invalid-" + System.currentTimeMillis() + ".bak"));
    }
    public static void writeAtomic(Path file, String content) throws java.io.IOException {
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
        try {
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            try { Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }
}
