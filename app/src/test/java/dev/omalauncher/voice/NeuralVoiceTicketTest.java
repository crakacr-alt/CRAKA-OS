package dev.omalauncher.voice;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public class NeuralVoiceTicketTest {
    @Test public void successAndFailureCompleteOnce() {
        NeuralVoiceTicket success = new NeuralVoiceTicket(3);
        assertTrue(success.isActive());
        assertTrue(success.complete());
        assertFalse(success.complete());
        success.fail();
        assertFalse(success.failed());
        NeuralVoiceTicket failure = new NeuralVoiceTicket(4);
        failure.fail();
        assertFalse(failure.isActive());
        assertTrue(failure.failed());
        assertTrue(failure.complete());
        assertTrue(failure.completed());
        assertFalse(failure.complete());
    }

    @Test public void competingCallbacksFinishOnce() throws Exception {
        NeuralVoiceTicket ticket = new NeuralVoiceTicket(7);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger completed = new AtomicInteger(0);
        Runnable callback = () -> {
            try { start.await(); } catch (InterruptedException e) { return; }
            if (ticket.complete()) completed.incrementAndGet();
        };
        Thread a = new Thread(callback);
        Thread b = new Thread(callback);
        a.start(); b.start(); start.countDown(); a.join(); b.join();
        assertEquals(1, completed.get());
    }

    @Test public void activityAndPopupCannotStopEachOther() {
        Object activity = new Object();
        Object popup = new Object();
        assertTrue(NeuralVoiceTicket.canStart(activity, null, false));
        assertFalse(NeuralVoiceTicket.canStart(popup, activity, true));
        assertFalse(NeuralVoiceTicket.canStart(activity, activity, true));
        assertFalse(NeuralVoiceTicket.canStart(null, activity, true));
        assertTrue(NeuralVoiceTicket.owns(activity, activity, 1));
        assertFalse(NeuralVoiceTicket.owns(popup, activity, 1));
        assertFalse(NeuralVoiceTicket.owns(activity, activity, 0));
        assertTrue(NeuralVoiceTicket.canStart(popup, null, false));
    }

    @Test public void rapidStopAndNewSpeakRejectsStaleFinish() {
        assertTrue(NeuralVoiceTicket.acceptsCompletion(5, 5, 1));
        assertFalse(NeuralVoiceTicket.acceptsCompletion(5, 6, 1));
        assertFalse(NeuralVoiceTicket.acceptsCompletion(6, 6, 0));
        assertTrue(NeuralVoiceTicket.acceptsCompletion(6, 6, 1));
    }
}
