package com.replit.mouseservice.action;

import java.awt.Point;

/**
 * Abstraction over OS-level mouse input. Allows movement strategies to be
 * unit-tested with a fake controller and lets future implementations swap
 * in JNA/{@code SendInput} (Phase 4) without touching the strategies.
 */
public interface MouseController {

    /** @return the current cursor location in screen coordinates. */
    Point currentLocation();

    /** Move the cursor to the given absolute screen coordinates. */
    void moveTo(int x, int y);

    /** Sleep on the current thread, restoring interrupt status on exception. */
    default void sleep(long millis) {
        if (millis <= 0) return;
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
