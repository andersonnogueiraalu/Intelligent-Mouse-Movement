package com.replit.mouseservice.state;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Records the timestamp of the most recently observed user interaction.
 *
 * <p>{@link com.replit.mouseservice.control.GlobalInputHook} (JNativeHook)
 * calls {@link #recordActivity()} on every real keyboard or mouse event.
 * {@link com.replit.mouseservice.control.ActivityDetector} reads
 * {@link #idleDurationMs()} to decide whether the user has been idle long
 * enough for a simulated movement to proceed.
 */
public final class LastActivityTracker {

    private final AtomicLong lastActivityMs;

    public LastActivityTracker() {
        this(System.currentTimeMillis());
    }

    public LastActivityTracker(long initialTimestampMs) {
        this.lastActivityMs = new AtomicLong(initialTimestampMs);
    }

    /** Mark "right now" as the most recent user activity. */
    public void recordActivity() {
        lastActivityMs.set(System.currentTimeMillis());
    }

    /** Mark a specific instant as the most recent user activity. */
    public void recordActivityAt(long epochMs) {
        lastActivityMs.set(epochMs);
    }

    public long lastActivityMs() {
        return lastActivityMs.get();
    }

    public long idleDurationMs() {
        return System.currentTimeMillis() - lastActivityMs.get();
    }
}
