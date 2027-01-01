package io.craka.os.vision;

import java.nio.charset.StandardCharsets;

final class QuestionPolicy {
    static final long GIB = 1024L * 1024 * 1024;
    static final long MAX_MODEL = 5 * GIB;
    static final long MIN_MODEL = GIB / 16;
    static final long DISK_RESERVE = GIB / 2;
    static final long RAM_RESERVE = GIB * 5 / 4;
    static final long RUN_RAM_RESERVE = GIB / 2;
    static final int MAX_PROMPT = 600;
    static final int MAX_JPEG = 1024 * 1024;

    static boolean hasLiteRtHeader(byte[] bytes) {
        byte[] expected = "LITERTLM".getBytes(StandardCharsets.US_ASCII);
        if (bytes.length < expected.length) return false;
        for (int i = 0; i < expected.length; i++) if (bytes[i] != expected[i]) return false;
        return true;
    }

    static long importLimit(long freeBytes) {
        if (freeBytes <= DISK_RESERVE) return 0;
        return Math.min(MAX_MODEL, freeBytes - DISK_RESERVE);
    }

    static boolean fileFits(long bytes, long freeBytes) {
        return bytes >= MIN_MODEL && bytes <= importLimit(freeBytes);
    }

    static boolean permitsStart(long modelBytes, long availableRam, boolean lowMemory,
                                boolean hot, boolean lowBattery) {
        return modelBytes >= MIN_MODEL && modelBytes <= MAX_MODEL && !lowMemory && !hot && !lowBattery
            && availableRam >= modelBytes + RAM_RESERVE;
    }

    static boolean permitsContinue(long availableRam, boolean lowMemory, boolean hot, boolean lowBattery) {
        return !lowMemory && !hot && !lowBattery && availableRam >= RUN_RAM_RESERVE;
    }

    static String prompt(String text, String fallback) {
        String clean = text == null ? "" : text.trim();
        if (clean.isEmpty()) return fallback;
        return clean.length() <= MAX_PROMPT ? clean : clean.substring(0, MAX_PROMPT);
    }

    static boolean hasOpaquePixel(int[] colors) {
        for (int color : colors) if ((color >>> 24) > 0) return true;
        return false;
    }

    static boolean hasVisibleInformation(int[] colors) {
        for (int color : colors) {
            if ((color >>> 24) > 0) {
                int rgb = color & 0x00ffffff;
                if (((rgb >>> 16) & 255) >= 4 || ((rgb >>> 8) & 255) >= 4 || (rgb & 255) >= 4)
                    return true;
            }
        }
        return false;
    }

    private QuestionPolicy() {}
}
