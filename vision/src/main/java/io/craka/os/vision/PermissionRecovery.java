package io.craka.os.vision;

final class PermissionRecovery {
    enum Action { REQUEST, RATIONALE, SETTINGS }

    static Action action(boolean requested, boolean rationale) {
        if (rationale) return Action.RATIONALE;
        return requested ? Action.SETTINGS : Action.REQUEST;
    }

    private PermissionRecovery() {}
}
