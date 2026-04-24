package com.replit.mouseservice.control;

import com.replit.mouseservice.config.MovementConfig;
import com.replit.mouseservice.state.ServiceState;
import com.replit.mouseservice.state.ServiceStateManager;
import com.replit.mouseservice.strategy.MixedStrategy;
import com.replit.mouseservice.strategy.MovementStrategy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Drives the movement loop on a single dedicated daemon thread.
 *
 * <p><strong>Two-speed scheduling</strong>: the scheduler runs at two
 * different rates depending on what it finds at each tick.
 * <ul>
 *   <li>When the user is <em>active</em> (below the inactivity threshold)
 *       or the service is paused, the tick is rescheduled after
 *       {@code checkIntervalMs} so the scheduler detects idleness quickly
 *       once the user stops typing/moving.</li>
 *   <li>After successfully executing a movement, the next tick is
 *       scheduled after a randomised delay from
 *       {@link MovementConfig.IntervalConfig}, giving the natural
 *       breathing room between synthetic movements.</li>
 * </ul>
 */
public final class MovementScheduler {

    private static final Logger log = LoggerFactory.getLogger(MovementScheduler.class);

    private final MovementStrategy strategy;
    private final ActivityDetector activityDetector;
    private final ServiceStateManager stateManager;
    private final MovementConfig.IntervalConfig interval;
    private final boolean pauseOnUserInput;
    private final SimulatedMovementListener simulatedMovementListener;
    private final long checkIntervalMs;

    private ScheduledExecutorService executor;

    /**
     * Convenience constructor: no simulation listener, check-interval
     * defaults to {@code interval.min()}.
     */
    public MovementScheduler(MovementStrategy strategy,
                             ActivityDetector activityDetector,
                             ServiceStateManager stateManager,
                             MovementConfig.IntervalConfig interval,
                             boolean pauseOnUserInput) {
        this(strategy, activityDetector, stateManager, interval,
                pauseOnUserInput, SimulatedMovementListener.NO_OP, interval.min());
    }

    /**
     * Convenience constructor: check-interval defaults to
     * {@code interval.min()}.
     */
    public MovementScheduler(MovementStrategy strategy,
                             ActivityDetector activityDetector,
                             ServiceStateManager stateManager,
                             MovementConfig.IntervalConfig interval,
                             boolean pauseOnUserInput,
                             SimulatedMovementListener simulatedMovementListener) {
        this(strategy, activityDetector, stateManager, interval,
                pauseOnUserInput, simulatedMovementListener, interval.min());
    }

    /**
     * Full constructor.
     *
     * @param checkIntervalMs how often the scheduler polls when the user is
     *                        active or the service is paused; must be &gt; 0
     */
    public MovementScheduler(MovementStrategy strategy,
                             ActivityDetector activityDetector,
                             ServiceStateManager stateManager,
                             MovementConfig.IntervalConfig interval,
                             boolean pauseOnUserInput,
                             SimulatedMovementListener simulatedMovementListener,
                             long checkIntervalMs) {
        if (interval.min() <= 0 || interval.max() < interval.min()) {
            throw new IllegalArgumentException(
                    "Invalid interval window: min=" + interval.min() + ", max=" + interval.max());
        }
        if (checkIntervalMs <= 0) {
            throw new IllegalArgumentException(
                    "checkIntervalMs must be > 0, got: " + checkIntervalMs);
        }
        this.strategy = strategy;
        this.activityDetector = activityDetector;
        this.stateManager = stateManager;
        this.interval = interval;
        this.pauseOnUserInput = pauseOnUserInput;
        this.simulatedMovementListener = simulatedMovementListener != null
                ? simulatedMovementListener
                : SimulatedMovementListener.NO_OP;
        this.checkIntervalMs = checkIntervalMs;
    }

    public synchronized void start() {
        if (executor != null && !executor.isShutdown()) {
            log.debug("Scheduler already running.");
            return;
        }
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "mouse-movement-scheduler");
            t.setDaemon(true);
            return t;
        });
        // When pauseOnUserInput is true the service records activity at
        // startup, so the user is initially "active".  Start with
        // checkIntervalMs so idleness is detected as soon as it begins
        // rather than after a full movement-interval delay.
        long initialDelay = pauseOnUserInput ? checkIntervalMs : nextDelayMs();
        scheduleNext(initialDelay);
        log.info("Scheduler started (movement window {} – {} ms, check interval {} ms).",
                interval.min(), interval.max(), checkIntervalMs);
    }

    public synchronized void stop() {
        if (executor == null) return;
        executor.shutdownNow();
        executor = null;
        log.info("Scheduler stopped.");
    }

    private void scheduleNext(long delayMs) {
        ScheduledExecutorService current = executor;
        if (current == null || current.isShutdown()) return;
        current.schedule(this::tick, delayMs, TimeUnit.MILLISECONDS);
    }

    private void tick() {
        // rescheduleMs tracks which delay to use after this tick.
        // Default: checkIntervalMs (user active / service paused branch).
        // Overridden to nextDelayMs() only when a movement actually ran.
        long rescheduleMs = checkIntervalMs;
        try {
            ServiceState state = stateManager.current();
            if (state == ServiceState.STOPPED) {
                return; // do not reschedule; finally block guards against stopped state
            }
            if (state != ServiceState.ACTIVE) {
                log.debug("Skipping tick — state is {}.", state);
                return; // reschedule with checkIntervalMs so Resume is noticed promptly
            }
            if (pauseOnUserInput && !activityDetector.isUserIdle()) {
                log.debug("user active — skipping (idle for {} ms, threshold {} ms).",
                        activityDetector.currentIdleMs(),
                        activityDetector.inactivityThresholdMs());
                return; // reschedule with checkIntervalMs for fast idle detection
            }
            simulatedMovementListener.beginSimulatedMovement();
            try {
                strategy.execute();
                // Log after execute() so MixedStrategy's lastPicked() is already set.
                log.info("idle — moving via {} (idle for {} ms, threshold {} ms).",
                        strategyLabel(),
                        activityDetector.currentIdleMs(),
                        activityDetector.inactivityThresholdMs());
            } finally {
                simulatedMovementListener.endSimulatedMovement();
            }
            // Movement executed — use the full randomised movement interval.
            rescheduleMs = nextDelayMs();
        } catch (Throwable t) {
            log.error("Strategy execution failed via {} — service continues.", strategyLabel(), t);
            // Keep the movement interval on failure too; don't hammer a broken strategy.
            rescheduleMs = nextDelayMs();
        } finally {
            if (!stateManager.isStopped()) {
                scheduleNext(rescheduleMs);
            }
        }
    }

    /**
     * Returns a human-readable strategy label for the INFO log.
     * For a {@link MixedStrategy} it appends the child that just ran, giving
     * {@code 'mixed' -> 'human-curve'} style output. For every other strategy
     * it returns just {@code 'strategy-name'}.
     *
     * <p>Must be called <em>after</em> {@code strategy.execute()} so that
     * {@link MixedStrategy#lastPicked()} is already populated.
     */
    private String strategyLabel() {
        if (strategy instanceof MixedStrategy ms) {
            MovementStrategy child = ms.lastPicked();
            if (child != null) {
                return "'" + strategy.name() + "' -> '" + child.name() + "'";
            }
        }
        return "'" + strategy.name() + "'";
    }

    private long nextDelayMs() {
        if (interval.min() == interval.max()) return interval.min();
        return ThreadLocalRandom.current().nextLong(interval.min(), interval.max() + 1);
    }
}
