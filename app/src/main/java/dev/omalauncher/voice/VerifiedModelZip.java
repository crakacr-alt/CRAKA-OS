package dev.omalauncher.voice;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class VerifiedModelZip {
    public static final class Part {
        public final String name;
        public final long size;
        public final String sha256;

        public Part(String name, long size, String sha256) {
            if (!name.matches("[a-zA-Z0-9._-]+/[a-zA-Z0-9._-]+") ||
                name.contains("..") || size < 0 || !sha256.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("Invalid model part specification");
            }
            this.name = name;
            this.size = size;
            this.sha256 = sha256;
        }
    }

    public interface Output {
        OutputStream open(Part part) throws IOException;
    }

    private VerifiedModelZip() {}

    public static void verify(
        InputStream input, List<Part> parts, Output output, BooleanSupplier cancelled, LongConsumer progress
    ) throws IOException {
        Map<String, Part> aliases = new HashMap<>();
        Set<String> directories = new HashSet<>();
        for (Part part : parts) {
            int slash = part.name.indexOf('/');
            String basename = part.name.substring(slash + 1);
            if (aliases.put(part.name, part) != null || aliases.put(basename, part) != null) {
                throw new IllegalArgumentException("Duplicate model part");
            }
            directories.add(part.name.substring(0, slash + 1));
        }
        Set<String> received = new HashSet<>();
        Set<String> seenDirectories = new HashSet<>();
        long total = 0;
        try (ZipInputStream zip = new ZipInputStream(input)) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                ensureActive(cancelled);
                if (entry.isDirectory()) {
                    if (!directories.contains(entry.getName()) || !seenDirectories.add(entry.getName()) || zip.read() != -1) {
                        throw new IOException("Unexpected model directory");
                    }
                    zip.closeEntry();
                    continue;
                }
                Part part = aliases.get(entry.getName());
                if (part == null || !received.add(part.name) || (entry.getSize() >= 0 && entry.getSize() != part.size)) {
                    throw new IOException("Unexpected, duplicate or wrong-sized model file");
                }
                MessageDigest digest = digest();
                long count = 0;
                try (OutputStream out = output.open(part)) {
                    byte[] buffer = new byte[65536];
                    for (int n; (n = zip.read(buffer)) != -1;) {
                        ensureActive(cancelled);
                        if (n > part.size - count) throw new IOException("Model file exceeds expected size");
                        out.write(buffer, 0, n);
                        digest.update(buffer, 0, n);
                        count += n;
                        total += n;
                        progress.accept(total);
                    }
                }
                if (count != part.size || !hex(digest.digest()).equals(part.sha256)) {
                    throw new IOException("Model file size or SHA-256 does not match");
                }
                zip.closeEntry();
            }
            ensureActive(cancelled);
            if (received.size() != parts.size()) throw new IOException("Model archive is incomplete");
        }
    }

    private static void ensureActive(BooleanSupplier cancelled) throws IOException {
        if (cancelled.getAsBoolean()) throw new IOException("Cancelled");
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            text.append(Character.forDigit((b >>> 4) & 15, 16));
            text.append(Character.forDigit(b & 15, 16));
        }
        return text.toString();
    }
}
