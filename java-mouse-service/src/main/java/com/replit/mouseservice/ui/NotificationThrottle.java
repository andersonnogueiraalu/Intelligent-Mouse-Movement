package com.replit.mouseservice.ui;

import java.util.function.LongSupplier;

/**
 * Rate-limits Active &lt;-&gt; Paused tray notifications so that a user who
 * triggers many state flips in quick succession (for example by tapping the
 * keyboard every few seconds with real input detection enabled) gets at most
 * one toast per configured window.
 *
 * <p>The throttle is intentionally simple: a notification is allowed if the
 * configured window has elapsed since the previous accepted notification.
 * Callers should still update the live tooltip on every transition — only the
 * balloon/toast is suppressed.
 *
 * <p>This class is not thread-safe; the tray UI funnels all state-change
 * callbacks onto the AWT event thread before consulting it.
 */
final class NotificationThrottle {

    private final long throttleMs;
    private final LongSupplier clock;
    private long lastNotifiedAtMs = Long.MIN_VALUE;

    NotificationThrottle(long throttleMs) {
        this(throttleMs, System::currentTimeMillis);
    }

    NotificationThrottle(long throttleMs, LongSupplier clock) {
        this.throttleMs = Math.max(0L, throttleMs);
        this.clock = clock;
    }

    long throttleMs() {
        return throttleMs;
    }

    /**
     * Returns {@code true} (and records the timestamp) if a notification may
     * fire now, or {@code false} if the previous notification was within the
     * throttle window. A throttle of 0 disables suppression entirely.
     */
    boolean tryNotify() {
        if (throttleMs == 0L) {
            lastNotifiedAtMs = clock.getAsLong();
            return true;
        }
        long now = clock.getAsLong();
        if (lastNotifiedAtMs != Long.MIN_VALUE && now - lastNotifiedAtMs < throttleMs) {
            return false;
        }
        lastNotifiedAtMs = now;
        return true;
    }
}
