package io.craka.os.vision;

import static org.junit.Assert.*;
import org.junit.Test;

public class PermissionRecoveryTest {
    @Test public void initialRequestIsAllowed() {
        assertEquals(PermissionRecovery.Action.REQUEST, PermissionRecovery.action(false, false));
    }
    @Test public void deniedWithRationaleCanRetryExplicitly() {
        assertEquals(PermissionRecovery.Action.RATIONALE, PermissionRecovery.action(true, true));
    }
    @Test public void permanentDenialOpensSettingsNotRequestLoop() {
        assertEquals(PermissionRecovery.Action.SETTINGS, PermissionRecovery.action(true, false));
    }
    @Test public void actualRationaleWinsOverStalePreference() {
        assertEquals(PermissionRecovery.Action.RATIONALE, PermissionRecovery.action(false, true));
    }
}
