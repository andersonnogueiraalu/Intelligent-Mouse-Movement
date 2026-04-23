package com.replit.mouseservice.state;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Records the timestamp of the most recently observed user interaction.
 *
 * <p>Phase 1 only writes to this tracker from the service itself (after
 * each simulated movement is treated as "the system did this, not a user").
 * Phase 2 is expected to plug in a global keyboard/mouse hook (e.g.
 * JNativeHook) that calls {@link #recordActivity()} on every real input.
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
