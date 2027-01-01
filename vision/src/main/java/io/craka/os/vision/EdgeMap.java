package io.craka.os.vision;

final class EdgeMap {
    static final int EDGE = 0xbb83f7b7;
    static final int MAX_PIXELS = 640 * 640;

    static int[] detect(int[] argb, int width, int height) {
        if (width < 1 || height < 1 || (long) width * height > MAX_PIXELS
                || argb.length != width * height) throw new IllegalArgumentException("Invalid frame");
        int[] luma = new int[argb.length];
        int[] overlay = new int[argb.length];
        for (int i = 0; i < argb.length; i++) {
            int p = argb[i];
            luma[i] = (77 * ((p >>> 16) & 255) + 150 * ((p >>> 8) & 255) + 29 * (p & 255)) >>> 8;
        }
        for (int y = 1; y < height - 1; y++) {
            for (int x = 1; x < width - 1; x++) {
                int i = y * width + x;
                int a = luma[i - width - 1], b = luma[i - width], c = luma[i - width + 1];
                int d = luma[i - 1], e = luma[i + 1];
                int f = luma[i + width - 1], g = luma[i + width], h = luma[i + width + 1];
                int gx = -a + c - 2 * d + 2 * e - f + h;
                int gy = -a - 2 * b - c + f + 2 * g + h;
                if (Math.abs(gx) + Math.abs(gy) >= 180) overlay[i] = EDGE;
            }
        }
        return overlay;
    }

    private EdgeMap() {}
}
