package dev.omalauncher.voice;

import java.util.concurrent.atomic.AtomicInteger;

public final class NeuralVoiceTicket {
    public final int generation;
    private static final int FAILED = 1;
    private static final int COMPLETED = 2;
    private final AtomicInteger state = new AtomicInteger(0);

    public NeuralVoiceTicket(int generation) {
        this.generation = generation;
    }

    public static boolean canStart(Object requested, Object active, boolean busy) {
        return !(active != null && active != requested) && !(requested != null && busy);
    }

    public static boolean owns(Object requested, Object active, int queued) {
        return requested != null && requested == active && queued > 0;
    }

    public static boolean acceptsCompletion(int eventGeneration, int currentGeneration, int queued) {
        return eventGeneration == currentGeneration && queued > 0;
    }

    public boolean isActive() { return state.get() == 0; }
    public boolean failed() { return (state.get() & FAILED) != 0; }
    public boolean completed() { return (state.get() & COMPLETED) != 0; }

    public void fail() {
        for (;;) {
            int before = state.get();
            if ((before & COMPLETED) != 0 || state.compareAndSet(before, before | FAILED)) return;
        }
    }

    public boolean complete() {
        for (;;) {
            int before = state.get();
            if ((before & COMPLETED) != 0) return false;
            if (state.compareAndSet(before, before | COMPLETED)) return true;
        }
    }
}
