package com.replit.mouseservice;

import com.replit.mouseservice.action.MouseController;
import com.replit.mouseservice.action.RobotMouseController;
import com.replit.mouseservice.config.AppConfig;
import com.replit.mouseservice.control.ActivityDetector;
import com.replit.mouseservice.control.MovementScheduler;
import com.replit.mouseservice.state.LastActivityTracker;
import com.replit.mouseservice.state.ServiceState;
import com.replit.mouseservice.state.ServiceStateManager;
import com.replit.mouseservice.strategy.MovementStrategy;
import com.replit.mouseservice.strategy.StrategySelector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.AWTException;

/**
 * Top-level service object: composition root that wires the four
 * architectural layers together (control, action, state, configuration).
 *
 * <p>Constructor injection is used throughout so each component is
 * unit-testable in isolation. No DI framework required.
 */
public final class MouseMovementService {

    private static final Logger log = LoggerFactory.getLogger(MouseMovementService.class);

    private final AppConfig config;
    private final ServiceStateManager stateManager;
    private final LastActivityTracker activityTracker;
    private final ActivityDetector activityDetector;
    private final MovementScheduler scheduler;

    public MouseMovementService(AppConfig config,
                                MouseController mouseController,
                                ServiceStateManager stateManager,
                                LastActivityTracker activityTracker) {
        this.config = config;
        this.stateManager = stateManager;
        this.activityTracker = activityTracker;

        MovementStrategy strategy = new StrategySelector(config.movement()).select(mouseController);

        this.activityDetector = new ActivityDetector(
                activityTracker,
                config.detection().inactivityThreshold()
        );

        this.scheduler = new MovementScheduler(
                strategy,
                activityDetector,
                stateManager,
                config.movement().interval(),
                config.behavior().pauseOnUserInput()
        );
    }

    /**
     * Build a service with the standard production wiring (Robot-based
     * mouse controller, fresh state objects).
     */
    public static MouseMovementService create(AppConfig config) {
        try {
            MouseController controller = new RobotMouseController();
            return new MouseMovementService(
                    config,
                    controller,
                    new ServiceStateManager(),
                    new LastActivityTracker()
            );
        } catch (AWTException e) {
            throw new IllegalStateException(
                    "Cannot initialise java.awt.Robot. " +
                            "A graphical environment (AWT-capable display) is required.", e);
        }
    }

    public synchronized void start() {
        if (!config.behavior().autoStart()) {
            log.info("auto_start is disabled — service started in PAUSED state.");
            stateManager.transitionTo(ServiceState.PAUSED);
        } else {
            stateManager.transitionTo(ServiceState.ACTIVE);
        }
        scheduler.start();
        log.info("Service started. State={}", stateManager.current());
    }

    public synchronized void pause() {
        stateManager.transitionTo(ServiceState.PAUSED);
        log.info("Service paused.");
    }

    public synchronized void resume() {
        stateManager.transitionTo(ServiceState.ACTIVE);
        log.info("Service resumed.");
    }

    public synchronized void stop() {
        stateManager.transitionTo(ServiceState.STOPPED);
        scheduler.stop();
        log.info("Service stopped.");
    }

    public ServiceState currentState() {
        return stateManager.current();
    }

    public LastActivityTracker activityTracker() {
        return activityTracker;
    }
}
