package dev.omalauncher.voice;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class VerifiedModelZipTest {
    private static byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    private static VerifiedModelZip.Part part(String name, String content) throws Exception {
        byte[] data = bytes(content);
        return new VerifiedModelZip.Part("model/" + name, data.length, VerifiedModelZip.hex(MessageDigest.getInstance("SHA-256").digest(data)));
    }
    private static byte[] zip(String... pairs) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (int i = 0; i < pairs.length; i += 2) {
                zip.putNextEntry(new ZipEntry(pairs[i]));
                zip.write(bytes(pairs[i + 1]));
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }
    private static void read(byte[] zip) throws Exception {
        VerifiedModelZip.verify(new ByteArrayInputStream(zip), List.of(part("a.onnx", "123"), part("b.bin", "xyz")), part -> new ByteArrayOutputStream(), () -> false, n -> {});
    }
    private static void rejects(byte[] content) throws Exception {
        try { read(content); fail("Unexpectedly accepted archive"); }
        catch (IOException expected) {}
    }
    @Test public void acceptsRootNamesAndNestedNames() throws Exception {
        read(zip("a.onnx", "123", "b.bin", "xyz"));
        read(zip("model/", "", "model/a.onnx", "123", "model/b.bin", "xyz"));
    }
    @Test public void rejectsWrongSizeAndHash() throws Exception {
        rejects(zip("a.onnx", "1234", "b.bin", "xyz"));
        rejects(zip("a.onnx", "12", "b.bin", "xyz"));
        rejects(zip("a.onnx", "456", "b.bin", "xyz"));
    }
    @Test public void rejectsMissingDuplicateUnexpectedAndTraversal() throws Exception {
        rejects(zip("a.onnx", "123"));
        rejects(zip("a.onnx", "123", "model/a.onnx", "123", "b.bin", "xyz"));
        rejects(zip("a.onnx", "123", "b.bin", "xyz", "other.txt", "a"));
        rejects(zip("../a.onnx", "123", "b.bin", "xyz"));
        rejects(zip("other/", "", "a.onnx", "123", "b.bin", "xyz"));
    }
    @Test public void progressAndCancellation() throws Exception {
        List<Long> progress = new ArrayList<>();
        byte[] input = zip("a.onnx", "123", "b.bin", "xyz");
        List<VerifiedModelZip.Part> parts = List.of(part("a.onnx", "123"), part("b.bin", "xyz"));
        VerifiedModelZip.verify(new ByteArrayInputStream(input), parts, part -> new ByteArrayOutputStream(), () -> false, progress::add);
        assertEquals(Long.valueOf(6), progress.get(progress.size() - 1));
        try {
            VerifiedModelZip.verify(new ByteArrayInputStream(input), parts, part -> new ByteArrayOutputStream(), () -> true, n -> {});
            fail("Expected cancellation");
        } catch (IOException expected) {}
    }
}
