package com.replit.mouseservice;

import com.replit.mouseservice.action.MouseController;
import com.replit.mouseservice.action.RobotMouseController;
import com.replit.mouseservice.config.AppConfig;
import com.replit.mouseservice.control.ActivityDetector;
import com.replit.mouseservice.control.GlobalInputHook;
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
    private final GlobalInputHook globalInputHook;

    public MouseMovementService(AppConfig config,
                                MouseController mouseController,
                                ServiceStateManager stateManager,
                                LastActivityTracker activityTracker) {
        this(config, mouseController, stateManager, activityTracker,
                new GlobalInputHook(activityTracker,
                        config.detection().simulatedMovementGraceMs()));
    }

    public MouseMovementService(AppConfig config,
                                MouseController mouseController,
                                ServiceStateManager stateManager,
                                LastActivityTracker activityTracker,
                                GlobalInputHook globalInputHook) {
        this.config = config;
        this.stateManager = stateManager;
        this.activityTracker = activityTracker;
        this.globalInputHook = globalInputHook;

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
                config.behavior().pauseOnUserInput(),
                globalInputHook,
                config.detection().checkInterval()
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
        // Only install the OS-wide input hook if the user actually wants the
        // service to pause on real activity — otherwise the hook is wasted work.
        if (config.behavior().pauseOnUserInput()) {
            // Start the hook before the scheduler so the very first tick
            // already sees a fresh activity timestamp if the user is busy.
            globalInputHook.start();
            // Reset the tracker so that 'idle since boot' doesn't immediately
            // satisfy the inactivity threshold the moment the service starts.
            activityTracker.recordActivity();
        } else {
            log.info("pause_on_user_input is disabled — skipping global input hook.");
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
        // Safe to call when the hook was never installed.
        globalInputHook.stop();
        log.info("Service stopped.");
    }

    public ServiceState currentState() {
        return stateManager.current();
    }

    public LastActivityTracker activityTracker() {
        return activityTracker;
    }

    /** Subscribe to state transitions. Useful for UI (tray notifications, etc). */
    public void addStateChangeListener(ServiceStateManager.StateChangeListener listener) {
        stateManager.addListener(listener);
    }

    public void removeStateChangeListener(ServiceStateManager.StateChangeListener listener) {
        stateManager.removeListener(listener);
    }
}
