package com.replit.mouseservice.ui;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NotificationThrottleTest {

    @Test
    void firstNotificationAlwaysAllowed() {
        AtomicLong now = new AtomicLong(1_000L);
        NotificationThrottle throttle = new NotificationThrottle(30_000L, now::get);

        assertTrue(throttle.tryNotify());
    }

    @Test
    void rapidFlipsWithinWindowAreSuppressed() {
        AtomicLong now = new AtomicLong(0L);
        NotificationThrottle throttle = new NotificationThrottle(30_000L, now::get);

        assertTrue(throttle.tryNotify());
        // 5 quick flips inside the throttle window — none should fire.
        for (int i = 0; i < 5; i++) {
            now.addAndGet(2_000L);
            assertFalse(throttle.tryNotify(), "flip at t=" + now.get() + " should be suppressed");
        }
    }

    @Test
    void notificationAllowedOnceWindowElapses() {
        AtomicLong now = new AtomicLong(0L);
        NotificationThrottle throttle = new NotificationThrottle(30_000L, now::get);

        assertTrue(throttle.tryNotify());
        now.set(29_999L);
        assertFalse(throttle.tryNotify());
        now.set(30_000L);
        assertTrue(throttle.tryNotify());
    }

    @Test
    void zeroThrottleDisablesSuppression() {
        AtomicLong now = new AtomicLong(0L);
        NotificationThrottle throttle = new NotificationThrottle(0L, now::get);

        assertTrue(throttle.tryNotify());
        assertTrue(throttle.tryNotify());
        assertTrue(throttle.tryNotify());
    }

    @Test
    void negativeThrottleClampedToZero() {
        AtomicLong now = new AtomicLong(0L);
        NotificationThrottle throttle = new NotificationThrottle(-500L, now::get);

        assertEquals(0L, throttle.throttleMs());
        assertTrue(throttle.tryNotify());
        assertTrue(throttle.tryNotify());
    }
}
