package com.replit.mouseservice.control;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.replit.mouseservice.config.MovementConfig;
import com.replit.mouseservice.state.LastActivityTracker;
import com.replit.mouseservice.state.ServiceState;
import com.replit.mouseservice.state.ServiceStateManager;
import com.replit.mouseservice.strategy.MixedStrategy;
import com.replit.mouseservice.strategy.MovementStrategy;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the per-cycle INFO log label when {@link MovementScheduler} is
 * driven by a {@link MixedStrategy}.
 */
class MovementSchedulerMixedLabelTest {

    @Test
    void infoLogIncludesChildNameWhenStrategyIsMixed() throws InterruptedException {
        MovementStrategy child = new MovementStrategy() {
            @Override public String name() { return "child-a"; }
            @Override public void execute() { /* no-op */ }
        };

        // Fixed random source always picks the first entry.
        MixedStrategy mixed = new MixedStrategy(
                List.of(new MixedStrategy.Entry(child, 1.0)),
                () -> 0.0);

        ServiceStateManager state = new ServiceStateManager();
        state.transitionTo(ServiceState.ACTIVE);

        // Always-idle detector (threshold 0 ms).
        LastActivityTracker tracker = new LastActivityTracker(0L);
        ActivityDetector detector = new ActivityDetector(tracker, 0L);

        MovementScheduler scheduler = new MovementScheduler(
                mixed, detector, state,
                new MovementConfig.IntervalConfig(200L, 200L),
                false // pauseOnUserInput=false → bypass idle check entirely
        );

        ListAppender<ILoggingEvent> appender = attachLogAppender(MovementScheduler.class);
        try {
            scheduler.start();

            // Wait up to 500ms for the INFO log to appear.
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(500);
            boolean found = false;
            while (System.nanoTime() < deadline && !found) {
                found = appender.list.stream()
                        .filter(e -> e.getLevel() == Level.INFO)
                        .map(ILoggingEvent::getFormattedMessage)
                        .anyMatch(m -> m.contains("'mixed' -> 'child-a'"));
                if (!found) {
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
                }
            }
            scheduler.stop();

            assertTrue(found,
                    "INFO log should contain \"'mixed' -> 'child-a'\" but got: "
                            + appender.list.stream()
                                    .filter(e -> e.getLevel() == Level.INFO)
                                    .map(ILoggingEvent::getFormattedMessage)
                                    .toList());
        } finally {
            detachLogAppender(MovementScheduler.class, appender);
        }
    }

    @Test
    void infoLogDoesNotIncludeArrowForNonMixedStrategy() throws InterruptedException {
        MovementStrategy plain = new MovementStrategy() {
            @Override public String name() { return "plain"; }
            @Override public void execute() { /* no-op */ }
        };

        ServiceStateManager state = new ServiceStateManager();
        state.transitionTo(ServiceState.ACTIVE);

        LastActivityTracker tracker = new LastActivityTracker(0L);
        ActivityDetector detector = new ActivityDetector(tracker, 0L);

        MovementScheduler scheduler = new MovementScheduler(
                plain, detector, state,
                new MovementConfig.IntervalConfig(200L, 200L),
                false
        );

        ListAppender<ILoggingEvent> appender = attachLogAppender(MovementScheduler.class);
        try {
            scheduler.start();

            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(500);
            boolean movingLogged = false;
            while (System.nanoTime() < deadline && !movingLogged) {
                movingLogged = appender.list.stream()
                        .filter(e -> e.getLevel() == Level.INFO)
                        .map(ILoggingEvent::getFormattedMessage)
                        .anyMatch(m -> m.contains("moving via"));
                if (!movingLogged) {
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
                }
            }
            scheduler.stop();

            assertTrue(movingLogged, "INFO log should contain 'moving via' for a non-mixed strategy");

            boolean hasArrow = appender.list.stream()
                    .filter(e -> e.getLevel() == Level.INFO)
                    .map(ILoggingEvent::getFormattedMessage)
                    .anyMatch(m -> m.contains("->"));
            assertTrue(!hasArrow,
                    "INFO log must NOT contain '->' for a non-mixed strategy");
        } finally {
            detachLogAppender(MovementScheduler.class, appender);
        }
    }

    private static ListAppender<ILoggingEvent> attachLogAppender(Class<?> cls) {
        Logger logger = (Logger) LoggerFactory.getLogger(cls);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        return appender;
    }

    private static void detachLogAppender(Class<?> cls, ListAppender<ILoggingEvent> appender) {
        Logger logger = (Logger) LoggerFactory.getLogger(cls);
        logger.detachAppender(appender);
        appender.stop();
    }
}
