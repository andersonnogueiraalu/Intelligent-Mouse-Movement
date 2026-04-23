package com.replit.mouseservice.control;

import com.replit.mouseservice.config.MovementConfig;
import com.replit.mouseservice.state.ServiceState;
import com.replit.mouseservice.state.ServiceStateManager;
import com.replit.mouseservice.strategy.MovementStrategy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Drives the movement loop on a single dedicated daemon thread. Each tick
 * picks a randomized delay from {@link MovementConfig.IntervalConfig} and
 * schedules the next tick before executing, so a slow strategy run never
 * compounds drift.
 */
public final class MovementScheduler {

    private static final Logger log = LoggerFactory.getLogger(MovementScheduler.class);

    private final MovementStrategy strategy;
    private final ActivityDetector activityDetector;
    private final ServiceStateManager stateManager;
    private final MovementConfig.IntervalConfig interval;
    private final boolean pauseOnUserInput;
    private final SimulatedMovementListener simulatedMovementListener;

    private ScheduledExecutorService executor;

    public MovementScheduler(MovementStrategy strategy,
                             ActivityDetector activityDetector,
                             ServiceStateManager stateManager,
                             MovementConfig.IntervalConfig interval,
                             boolean pauseOnUserInput) {
        this(strategy, activityDetector, stateManager, interval,
                pauseOnUserInput, SimulatedMovementListener.NO_OP);
    }

    public MovementScheduler(MovementStrategy strategy,
                             ActivityDetector activityDetector,
                             ServiceStateManager stateManager,
                             MovementConfig.IntervalConfig interval,
                             boolean pauseOnUserInput,
                             SimulatedMovementListener simulatedMovementListener) {
        if (interval.min() <= 0 || interval.max() < interval.min()) {
            throw new IllegalArgumentException(
                    "Invalid interval window: min=" + interval.min() + ", max=" + interval.max());
        }
        this.strategy = strategy;
        this.activityDetector = activityDetector;
        this.stateManager = stateManager;
        this.interval = interval;
        this.pauseOnUserInput = pauseOnUserInput;
        this.simulatedMovementListener = simulatedMovementListener != null
                ? simulatedMovementListener
                : SimulatedMovementListener.NO_OP;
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
        scheduleNext(nextDelayMs());
        log.info("Scheduler started (interval window {} – {} ms).", interval.min(), interval.max());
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
        try {
            ServiceState state = stateManager.current();
            if (state == ServiceState.STOPPED) {
                return;
            }
            if (state != ServiceState.ACTIVE) {
                log.debug("Skipping tick — state is {}.", state);
                return;
            }
            if (pauseOnUserInput && !activityDetector.isUserIdle()) {
                log.info("user active — skipping (idle for {} ms, threshold {} ms).",
                        activityDetector.currentIdleMs(),
                        activityDetector.inactivityThresholdMs());
                return;
            }
            log.info("idle — moving via '{}' (idle for {} ms, threshold {} ms).",
                    strategy.name(),
                    activityDetector.currentIdleMs(),
                    activityDetector.inactivityThresholdMs());
            simulatedMovementListener.beginSimulatedMovement();
            try {
                strategy.execute();
            } finally {
                simulatedMovementListener.endSimulatedMovement();
            }
        } catch (Throwable t) {
            log.error("Strategy execution failed — service continues.", t);
        } finally {
            if (!stateManager.isStopped()) {
                scheduleNext(nextDelayMs());
            }
        }
    }

    private long nextDelayMs() {
        if (interval.min() == interval.max()) return interval.min();
        return ThreadLocalRandom.current().nextLong(interval.min(), interval.max() + 1);
    }
}
