package io.craka.os.vision;

import java.util.concurrent.locks.ReentrantLock;

public final class ModelAccess {
    public static final ReentrantLock LOCK = new ReentrantLock(true);
    private ModelAccess() {}
}
