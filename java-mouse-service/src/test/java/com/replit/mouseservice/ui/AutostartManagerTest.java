package com.replit.mouseservice.ui;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutostartManagerTest {

    private final AutostartManager manager = new AutostartManager("UnitTestProbe");

    @Test
    void supportsOnlyWindows() {
        boolean isWin = System.getProperty("os.name", "")
                .toLowerCase(Locale.ROOT).contains("win");
        assertEquals(isWin, manager.isSupported());
    }

    @Test
    void isEnabledIsFalseOnNonWindows() {
        if (manager.isSupported()) {
            return; // Don't touch the real registry on Windows CI.
        }
        assertFalse(manager.isEnabled());
    }

    @Test
    void enableIsNoOpOnNonWindows() {
        if (manager.isSupported()) {
            return;
        }
        // Should not throw and should not pretend it succeeded.
        assertFalse(manager.enable("\"C:\\some\\path.exe\""));
    }

    @Test
    void disableIsNoOpOnNonWindows() {
        if (manager.isSupported()) {
            return;
        }
        // Disabling a non-existent entry is treated as already-disabled.
        assertTrue(manager.disable());
    }

    @Test
    void launcherCommandIsAlwaysQuoted() {
        String cmd = AutostartManager.detectLauncherCommand();
        assertNotNull(cmd);
        assertTrue(cmd.startsWith("\""), "Expected quoted launcher path, got: " + cmd);
    }
}
