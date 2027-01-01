package io.craka.os.vision;

import static org.junit.Assert.*;
import org.junit.Test;

public class ModelFormatTest {
    @Test public void acceptsIdentifierAtSpecifiedOffset() {
        assertTrue(ModelFormat.hasTfliteHeader(new byte[]{8,0,0,0,'T','F','L','3'}));
    }
    @Test public void rejectsTruncatedAndMisplacedIdentifier() {
        assertFalse(ModelFormat.hasTfliteHeader(new byte[]{'T','F','L','3'}));
        assertFalse(ModelFormat.hasTfliteHeader(new byte[]{'T','F','L','3',0,0,0,0}));
        assertFalse(ModelFormat.hasTfliteHeader(new byte[]{0,0,0,0,'T','F','L','2'}));
    }
    @Test public void shortReadStaysShort() throws java.io.IOException {
        assertArrayEquals(new byte[]{1,2,3}, ModelFormat.readHeader(new java.io.ByteArrayInputStream(new byte[]{1,2,3})));
    }
}
