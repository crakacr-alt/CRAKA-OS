package io.craka.os.vision;

import java.io.InputStream;
import java.io.IOException;
import java.util.Arrays;

final class ModelFormat {
    static boolean hasTfliteHeader(byte[] bytes) {
        return bytes.length >= 8 && bytes[4] == 'T' && bytes[5] == 'F' && bytes[6] == 'L' && bytes[7] == '3';
    }

    static byte[] readHeader(InputStream input) throws IOException {
        byte[] buffer = new byte[8];
        int offset = 0;
        while (offset < buffer.length) {
            int value = input.read();
            if (value < 0) break;
            buffer[offset++] = (byte) value;
        }
        return Arrays.copyOf(buffer, offset);
    }

    private ModelFormat() {}
}
