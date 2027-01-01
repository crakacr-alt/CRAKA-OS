package io.craka.os.vision;

import static org.junit.Assert.*;
import org.junit.Test;
import java.nio.charset.StandardCharsets;

public class QuestionPolicyTest {
    @Test public void headerMustMatchAndNotBeTruncated() {
        assertTrue(QuestionPolicy.hasLiteRtHeader("LITERTLM".getBytes(StandardCharsets.US_ASCII)));
        assertFalse(QuestionPolicy.hasLiteRtHeader("LITERTL".getBytes(StandardCharsets.US_ASCII)));
        assertFalse(QuestionPolicy.hasLiteRtHeader("TFL3junk".getBytes(StandardCharsets.US_ASCII)));
    }
    @Test public void importBoundPreservesDiskReserve() {
        long need = 3 * QuestionPolicy.GIB;
        assertFalse(QuestionPolicy.fileFits(need, need));
        assertTrue(QuestionPolicy.fileFits(need, need + QuestionPolicy.DISK_RESERVE));
        assertEquals(QuestionPolicy.MAX_MODEL, QuestionPolicy.importLimit(Long.MAX_VALUE));
        assertEquals(0, QuestionPolicy.importLimit(Long.MIN_VALUE));
    }
    @Test public void modelSizesStayBounded() {
        assertFalse(QuestionPolicy.fileFits(0, Long.MAX_VALUE));
        assertFalse(QuestionPolicy.fileFits(QuestionPolicy.MAX_MODEL + 1, Long.MAX_VALUE));
    }
    @Test public void firstLoadRequiresHeadroomAndSafety() {
        long model = 4 * QuestionPolicy.GIB;
        long room = model + QuestionPolicy.RAM_RESERVE;
        assertTrue(QuestionPolicy.permitsStart(model, room, false, false, false));
        assertFalse(QuestionPolicy.permitsStart(model, room - 1, false, false, false));
        assertFalse(QuestionPolicy.permitsStart(model, room, true, false, false));
        assertFalse(QuestionPolicy.permitsStart(model, room, false, true, false));
        assertFalse(QuestionPolicy.permitsStart(model, room, false, false, true));
    }
    @Test public void alreadyLoadedModelUsesRuntimeHeadroomNotModelSize() {
        assertTrue(QuestionPolicy.permitsContinue(QuestionPolicy.RUN_RAM_RESERVE, false, false, false));
        assertFalse(QuestionPolicy.permitsContinue(QuestionPolicy.RUN_RAM_RESERVE - 1, false, false, false));
        assertFalse(QuestionPolicy.permitsContinue(Long.MAX_VALUE, false, true, false));
    }
    @Test public void blankPromptUsesDefaultAndUserPromptStaysBounded() {
        assertEquals("describe", QuestionPolicy.prompt("  ", "describe"));
        assertEquals("custom", QuestionPolicy.prompt(" custom ", "describe"));
        assertEquals(600, QuestionPolicy.prompt("x".repeat(900), "describe").length());
    }
    @Test public void emptyFramesAreRejectedWithoutInventingAnAnswerForBlackScene() {
        assertFalse(QuestionPolicy.hasOpaquePixel(new int[]{0, 0x00ffffff}));
        assertTrue(QuestionPolicy.hasOpaquePixel(new int[]{0xff000000}));
        assertFalse(QuestionPolicy.hasVisibleInformation(new int[]{0xff000000, 0x00ffffff}));
        assertTrue(QuestionPolicy.hasVisibleInformation(new int[]{0xff000004}));
    }
}
