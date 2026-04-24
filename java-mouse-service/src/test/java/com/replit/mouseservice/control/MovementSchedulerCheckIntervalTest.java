package com.replit.mouseservice.control;

import com.replit.mouseservice.config.MovementConfig;
import com.replit.mouseservice.state.LastActivityTracker;
import com.replit.mouseservice.state.ServiceState;
import com.replit.mouseservice.state.ServiceStateManager;
import com.replit.mouseservice.strategy.MovementStrategy;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies that {@link MovementScheduler} uses {@code checkIntervalMs} to
 * poll idleness when the user is active, and only switches to the longer
 * movement-interval delay once a movement has actually been executed.
 */
class MovementSchedulerCheckIntervalTest {

    /**
     * Movement fires promptly after the inactivity threshold elapses,
     * well within the first movement-interval period, because the scheduler
     * polls at the shorter checkIntervalMs rate.
     */
    @Test
    void movementFiresPromptlyOncePollIntervalDetectsIdleness() throws InterruptedException {
        AtomicInteger executions = new AtomicInteger(0);
        MovementStrategy strategy = new MovementStrategy() {
            @Override public String name() { return "test"; }
            @Override public void execute() { executions.incrementAndGet(); }
        };

        ServiceStateManager state = new ServiceStateManager();
        state.transitionTo(ServiceState.ACTIVE);

        // User starts "active" (just recorded activity).
        LastActivityTracker tracker = new LastActivityTracker();
        tracker.recordActivity();

        // Inactivity threshold: 60ms.  The user will naturally become idle
        // without any further recordActivity() calls.
        ActivityDetector detector = new ActivityDetector(tracker, 60L);

        long checkIntervalMs = 20L;
        long movementIntervalMs = 10_000L; // deliberately very long

        MovementScheduler scheduler = new MovementScheduler(
                strategy, detector, state,
                new MovementConfig.IntervalConfig(movementIntervalMs, movementIntervalMs),
                true,
                SimulatedMovementListener.NO_OP,
                checkIntervalMs
        );
        scheduler.start();

        // The scheduler polls every 20ms.  After ~60ms the threshold passes,
        // so a movement should fire within ~80ms of startup.
        // We give it a generous 600ms to stay well clear of CI slowness.
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(600);
        while (executions.get() == 0 && System.nanoTime() < deadline) {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
        scheduler.stop();

        assertTrue(executions.get() >= 1,
                "Movement should fire within 600ms (check interval 20ms, threshold 60ms, " +
                "movement interval 10 000ms)");
    }

    /**
     * While the user is continuously active no movement should be
     * attempted — the checkInterval only polls; it does not bypass the
     * inactivity guard.
     */
    @Test
    void noMovementWhileUserRemainsActive() throws InterruptedException {
        AtomicInteger executions = new AtomicInteger(0);
        MovementStrategy strategy = new MovementStrategy() {
            @Override public String name() { return "test"; }
            @Override public void execute() { executions.incrementAndGet(); }
        };

        ServiceStateManager state = new ServiceStateManager();
        state.transitionTo(ServiceState.ACTIVE);

        // inactivity threshold: 5_000ms — very long, user will never reach it
        LastActivityTracker tracker = new LastActivityTracker();
        ActivityDetector detector = new ActivityDetector(tracker, 5_000L);

        long checkIntervalMs = 15L;

        MovementScheduler scheduler = new MovementScheduler(
                strategy, detector, state,
                new MovementConfig.IntervalConfig(100L, 100L),
                true,
                SimulatedMovementListener.NO_OP,
                checkIntervalMs
        );
        scheduler.start();

        // Keep the "user active" by refreshing the timestamp every 10ms for 150ms.
        // The scheduler is polling every 15ms.  The inactivity threshold is 5 000ms,
        // so no movement should ever fire.
        long start = System.nanoTime();
        while (System.nanoTime() - start < TimeUnit.MILLISECONDS.toNanos(150)) {
            tracker.recordActivity();
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
        scheduler.stop();

        assertEquals(0, executions.get(),
                "Movement must not fire while user is continuously active");
    }

    /**
     * After a movement executes the next tick is delayed by the movement
     * interval (not by checkIntervalMs), so the service does not hammer
     * the mouse at check-interval speed.
     */
    @Test
    void movementIntervalGovernsPacingAfterExecution() throws InterruptedException {
        AtomicInteger executions = new AtomicInteger(0);
        MovementStrategy strategy = new MovementStrategy() {
            @Override public String name() { return "test"; }
            @Override public void execute() { executions.incrementAndGet(); }
        };

        ServiceStateManager state = new ServiceStateManager();
        state.transitionTo(ServiceState.ACTIVE);

        // User is idle from the start (threshold 0ms — always idle).
        LastActivityTracker tracker = new LastActivityTracker(0L);
        ActivityDetector detector = new ActivityDetector(tracker, 0L);

        long checkIntervalMs = 10L;
        long movementIntervalMs = 200L; // longer than the test window below

        MovementScheduler scheduler = new MovementScheduler(
                strategy, detector, state,
                new MovementConfig.IntervalConfig(movementIntervalMs, movementIntervalMs),
                true,
                SimulatedMovementListener.NO_OP,
                checkIntervalMs
        );
        scheduler.start();

        // Wait for the first movement to fire (threshold 0 → should be quick).
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(500);
        while (executions.get() == 0 && System.nanoTime() < deadline) {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
        }

        int afterFirst = executions.get();
        assertTrue(afterFirst >= 1, "At least one movement should have fired");

        // After the first movement the scheduler uses movementIntervalMs (200ms).
        // Within 80ms (less than half the movement interval), no second movement
        // should have fired.
        LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(80));
        scheduler.stop();

        assertEquals(afterFirst, executions.get(),
                "Second movement should not fire within 80ms because movement interval is 200ms");
    }

    /** Invalid checkIntervalMs is rejected immediately at construction time. */
    @Test
    void negativeCheckIntervalIsRejected() {
        ServiceStateManager state = new ServiceStateManager();
        LastActivityTracker tracker = new LastActivityTracker(0L);
        ActivityDetector detector = new ActivityDetector(tracker, 0L);

        assertThrows(IllegalArgumentException.class, () ->
                new MovementScheduler(
                        new MovementStrategy() {
                            @Override public String name() { return "t"; }
                            @Override public void execute() { }
                        },
                        detector,
                        state,
                        new MovementConfig.IntervalConfig(100L, 100L),
                        false,
                        SimulatedMovementListener.NO_OP,
                        0L  // invalid
                )
        );
    }
}
