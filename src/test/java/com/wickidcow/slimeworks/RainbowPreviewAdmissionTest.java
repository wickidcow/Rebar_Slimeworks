package com.wickidcow.slimeworks;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class RainbowPreviewAdmissionTest {
    @TempDir Path root;
    private static final byte[] MATCHING = "deterministic preview digest fixture".getBytes(StandardCharsets.UTF_8);
    private Path marker() { return root.resolve(RainbowPreviewAdmission.MARKER); }
    private Path pack() { return root.resolve(RainbowPreviewAdmission.PACK); }
    private static InputStream manifest(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.US_ASCII));
    }
    private static String sha(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    @Test void ordinaryInstallDoesNotRequirePackOrManifest() throws Exception {
        assertFalse(RainbowPreviewAdmission.verifyAndMark(root, false, null));
        assertFalse(Files.exists(marker()));
    }

    @Test void ordinaryJarCannotActivatePreview() throws Exception {
        Files.write(pack(), MATCHING);
        assertThrows(IllegalStateException.class,
                () -> RainbowPreviewAdmission.verifyAndMark(root, true, null));
        assertFalse(Files.exists(marker()));
    }

    @Test void malformedOrOverlongManifestCannotActivate() throws Exception {
        Files.write(pack(), MATCHING);
        for (String value : new String[]{"", "invalid", "A".repeat(64), "0".repeat(129),
                sha(MATCHING) + " ".repeat(129)}) {
            assertThrows(IllegalStateException.class,
                    () -> RainbowPreviewAdmission.verifyAndMark(root, true, manifest(value)));
        }
        assertFalse(Files.exists(marker()));
    }

    @Test void missingDirectoryOversizedOrWrongPackCannotActivate() throws Exception {
        String expected = sha(MATCHING);
        assertThrows(IllegalStateException.class,
                () -> RainbowPreviewAdmission.verifyAndMark(root, true, manifest(expected)));
        Files.createDirectory(pack());
        assertThrows(IllegalStateException.class,
                () -> RainbowPreviewAdmission.verifyAndMark(root, true, manifest(expected)));
        Files.delete(pack());
        try (var file = new RandomAccessFile(pack().toFile(), "rw")) {
            file.setLength(RainbowPreviewAdmission.MAX_PACK_BYTES + 1);
        }
        assertThrows(IllegalStateException.class,
                () -> RainbowPreviewAdmission.verifyAndMark(root, true, manifest(expected)));
        Files.writeString(pack(), "wrong pack");
        assertThrows(IllegalStateException.class,
                () -> RainbowPreviewAdmission.verifyAndMark(root, true, manifest(expected)));
        assertFalse(Files.exists(marker()));
    }

    @Test void pairedPackAdmittedAndMarkerPreservedOnRestart() throws Exception {
        Files.write(pack(), MATCHING);
        String expected = sha(MATCHING);
        assertTrue(RainbowPreviewAdmission.verifyAndMark(root, true, manifest(expected + "\n")));
        assertTrue(Files.isRegularFile(marker()));
        Files.writeString(marker(), "existing preview-world marker");
        assertTrue(RainbowPreviewAdmission.verifyAndMark(root, true, manifest(expected)));
        assertEquals("existing preview-world marker", Files.readString(marker()));
        Files.writeString(pack(), "changed after first boot");
        assertThrows(IllegalStateException.class,
                () -> RainbowPreviewAdmission.verifyAndMark(root, true, manifest(expected)));
        assertEquals("existing preview-world marker", Files.readString(marker()));
        assertThrows(IllegalStateException.class,
                () -> RainbowPreviewAdmission.verifyAndMark(root, false, null));
    }

    @Test void directoryMarkerCannotBeIgnoredOrOverwritten() throws Exception {
        Files.write(pack(), MATCHING);
        Files.createDirectory(marker());
        assertThrows(IllegalStateException.class,
                () -> RainbowPreviewAdmission.verifyAndMark(root, false, null));
        assertThrows(IllegalStateException.class,
                () -> RainbowPreviewAdmission.verifyAndMark(root, true, manifest(sha(MATCHING))));
        assertTrue(Files.isDirectory(marker()));
    }
}
