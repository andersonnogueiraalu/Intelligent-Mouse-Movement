package com.replit.mouseservice.control;

import com.replit.mouseservice.state.LastActivityTracker;

/**
 * Decides whether the user has been idle long enough that the service
 * should perform a movement. Currently a thin wrapper over
 * {@link LastActivityTracker}; in Phase 2 it will own the JNativeHook
 * listener as well so it can both observe and report inactivity.
 */
public final class ActivityDetector {

    private final LastActivityTracker tracker;
    private final long inactivityThresholdMs;

    public ActivityDetector(LastActivityTracker tracker, long inactivityThresholdMs) {
        if (inactivityThresholdMs < 0) {
            throw new IllegalArgumentException("inactivityThresholdMs must be >= 0");
        }
        this.tracker = tracker;
        this.inactivityThresholdMs = inactivityThresholdMs;
    }

    public boolean isUserIdle() {
        return tracker.idleDurationMs() >= inactivityThresholdMs;
    }

    public long inactivityThresholdMs() {
        return inactivityThresholdMs;
    }

    public long currentIdleMs() {
        return tracker.idleDurationMs();
    }
}
