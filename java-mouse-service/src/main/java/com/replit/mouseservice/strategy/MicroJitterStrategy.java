package com.replit.mouseservice.strategy;

import com.replit.mouseservice.action.MouseController;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Point;

/**
 * Recommended default strategy: move the cursor +1px on the X axis, wait
 * a short beat, then move it back -1px. The net displacement is zero and
 * the movement is imperceptible to the user, but it is enough to reset
 * the OS-level idle timer that triggers screen lock and hibernation.
 */
public final class MicroJitterStrategy implements MovementStrategy {

    public static final String NAME = "micro-jitter";

    private static final Logger log = LoggerFactory.getLogger(MicroJitterStrategy.class);
    private static final long DEFAULT_PAUSE_MS = 100L;

    private final MouseController controller;
    private final long pauseMs;

    public MicroJitterStrategy(MouseController controller) {
        this(controller, DEFAULT_PAUSE_MS);
    }

    public MicroJitterStrategy(MouseController controller, long pauseMs) {
        this.controller = controller;
        this.pauseMs = pauseMs;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public void execute() {
        Point origin = controller.currentLocation();
        log.debug("Micro-jitter from ({}, {})", origin.x, origin.y);
        controller.moveTo(origin.x + 1, origin.y);
        controller.sleep(pauseMs);
        controller.moveTo(origin.x, origin.y);
    }
}
