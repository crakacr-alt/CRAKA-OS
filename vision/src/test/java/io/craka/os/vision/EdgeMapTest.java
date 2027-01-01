package io.craka.os.vision;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.Arrays;

public class EdgeMapTest {
    @Test public void flatSceneHasNoEdges() {
        int[] input = new int[25];
        Arrays.fill(input, 0xff808080);
        assertArrayEquals(new int[25], EdgeMap.detect(input, 5, 5));
    }
    @Test public void realVerticalBoundaryIsLocalized() {
        int[] input = new int[25];
        for (int y = 0; y < 5; y++) for (int x = 0; x < 5; x++)
            input[y * 5 + x] = x < 2 ? 0xff000000 : 0xffffffff;
        int[] before = input.clone();
        int[] out = EdgeMap.detect(input, 5, 5);
        assertArrayEquals(before, input);
        for (int y = 1; y < 4; y++) {
            assertEquals(EdgeMap.EDGE, out[y * 5 + 1]);
            assertEquals(EdgeMap.EDGE, out[y * 5 + 2]);
            assertEquals(0, out[y * 5 + 3]);
        }
    }
    @Test public void narrowImageDoesNotReadOutside() {
        assertArrayEquals(new int[3], EdgeMap.detect(new int[3], 1, 3));
    }
    @Test(expected = IllegalArgumentException.class) public void rejectsWrongBufferLength() {
        EdgeMap.detect(new int[3], 2, 2);
    }
    @Test(expected = IllegalArgumentException.class) public void rejectsOversize() {
        EdgeMap.detect(new int[4], Integer.MAX_VALUE, Integer.MAX_VALUE);
    }
}
