package com.replit.mouseservice.control;

import com.replit.mouseservice.config.MovementConfig;
import com.replit.mouseservice.state.LastActivityTracker;
import com.replit.mouseservice.state.ServiceState;
import com.replit.mouseservice.state.ServiceStateManager;
import com.replit.mouseservice.strategy.MovementStrategy;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that {@link MovementScheduler} brackets every strategy
 * execution with begin/end calls on its {@link SimulatedMovementListener},
 * even when the strategy throws — so the global input hook can reliably
 * ignore self-generated mouse events.
 */
class MovementSchedulerSimulationListenerTest {

    @Test
    void beginEndIsCalledAroundExecute() throws InterruptedException {
        RecordingListener listener = new RecordingListener();
        AtomicInteger executions = new AtomicInteger(0);

        MovementStrategy strategy = new MovementStrategy() {
            @Override public String name() { return "test"; }
            @Override public void execute() {
                // While inside execute(), the listener must already be in begin state.
                assertEquals(1, listener.activeDepth.get(),
                        "Listener must be 'in simulation' during execute()");
                executions.incrementAndGet();
            }
        };

        ServiceStateManager state = new ServiceStateManager();
        state.transitionTo(ServiceState.ACTIVE);
        LastActivityTracker tracker = new LastActivityTracker(0L);
        ActivityDetector detector = new ActivityDetector(tracker, 0L);

        MovementScheduler scheduler = new MovementScheduler(
                strategy,
                detector,
                state,
                new MovementConfig.IntervalConfig(10L, 10L),
                true,
                listener
        );
        scheduler.start();

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (executions.get() == 0 && System.nanoTime() < deadline) {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
        scheduler.stop();

        assertTrue(executions.get() >= 1, "Strategy should have run at least once");
        assertEquals(0, listener.activeDepth.get(),
                "begin/end must be balanced");
        // First two events recorded must be begin then end.
        assertTrue(listener.events.size() >= 2, "Expected at least one begin/end pair");
        assertEquals("begin", listener.events.get(0));
        assertEquals("end", listener.events.get(1));
    }

    @Test
    void endIsCalledEvenWhenStrategyThrows() throws InterruptedException {
        RecordingListener listener = new RecordingListener();
        AtomicInteger executions = new AtomicInteger(0);

        MovementStrategy strategy = new MovementStrategy() {
            @Override public String name() { return "boom"; }
            @Override public void execute() {
                executions.incrementAndGet();
                throw new RuntimeException("kaboom");
            }
        };

        ServiceStateManager state = new ServiceStateManager();
        state.transitionTo(ServiceState.ACTIVE);
        LastActivityTracker tracker = new LastActivityTracker(0L);
        ActivityDetector detector = new ActivityDetector(tracker, 0L);

        MovementScheduler scheduler = new MovementScheduler(
                strategy, detector, state,
                new MovementConfig.IntervalConfig(10L, 10L),
                true, listener);
        scheduler.start();

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (executions.get() == 0 && System.nanoTime() < deadline) {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
        scheduler.stop();

        assertEquals(0, listener.activeDepth.get(),
                "end must run even when execute() throws");
    }

    private static final class RecordingListener implements SimulatedMovementListener {
        final AtomicInteger activeDepth = new AtomicInteger(0);
        final List<String> events = new ArrayList<>();

        @Override public synchronized void beginSimulatedMovement() {
            activeDepth.incrementAndGet();
            events.add("begin");
        }
        @Override public synchronized void endSimulatedMovement() {
            activeDepth.decrementAndGet();
            events.add("end");
        }
    }
}
