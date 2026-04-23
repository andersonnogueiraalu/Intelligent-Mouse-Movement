package com.replit.mouseservice.strategy;

import com.replit.mouseservice.action.MouseController;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Point;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Picks a random direction within a 5–10 pixel radius, briefly nudges the
 * cursor, then returns it to the origin. More noticeable than
 * {@link MicroJitterStrategy} but harder for software to fingerprint as
 * synthetic input.
 */
public final class RandomSmallMovementStrategy implements MovementStrategy {

    public static final String NAME = "random-small";

    private static final Logger log = LoggerFactory.getLogger(RandomSmallMovementStrategy.class);

    private static final int MIN_RADIUS_PX = 5;
    private static final int MAX_RADIUS_PX = 10;
    private static final long HOLD_MS = 150L;

    private final MouseController controller;

    public RandomSmallMovementStrategy(MouseController controller) {
        this.controller = controller;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public void execute() {
        Point origin = controller.currentLocation();
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        double angle = rng.nextDouble(0.0, Math.PI * 2);
        int radius = rng.nextInt(MIN_RADIUS_PX, MAX_RADIUS_PX + 1);

        int dx = (int) Math.round(Math.cos(angle) * radius);
        int dy = (int) Math.round(Math.sin(angle) * radius);

        int targetX = origin.x + dx;
        int targetY = origin.y + dy;

        log.debug("Random-small move from ({}, {}) by ({}, {})", origin.x, origin.y, dx, dy);

        // Step out in 3 small hops so the motion looks less mechanical.
        for (int step = 1; step <= 3; step++) {
            int sx = origin.x + (int) Math.round((dx * step) / 3.0);
            int sy = origin.y + (int) Math.round((dy * step) / 3.0);
            controller.moveTo(sx, sy);
            controller.sleep(20);
        }

        controller.sleep(HOLD_MS);

        // Return to origin in 3 hops.
        for (int step = 2; step >= 0; step--) {
            int sx = origin.x + (int) Math.round((dx * step) / 3.0);
            int sy = origin.y + (int) Math.round((dy * step) / 3.0);
            controller.moveTo(sx, sy);
            controller.sleep(20);
        }
        // Belt-and-braces: snap back to exact origin.
        controller.moveTo(origin.x, origin.y);
    }
}
