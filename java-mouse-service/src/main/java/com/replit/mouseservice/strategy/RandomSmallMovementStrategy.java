package com.replit.mouseservice.strategy;

import com.replit.mouseservice.action.MouseController;
import com.replit.mouseservice.config.MovementConfig.RandomSmallConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Point;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Picks a random direction, nudges the cursor outward in configurable
 * incremental hops, holds briefly at the apex, then returns to origin along
 * the same axis. More noticeable than {@link MicroJitterStrategy} but harder
 * for software to fingerprint as synthetic input.
 *
 * <p>All timing and distance values are supplied via {@link RandomSmallConfig}
 * so users can tune the look from {@code config.yaml} without recompiling.
 */
public final class RandomSmallMovementStrategy implements MovementStrategy {

    public static final String NAME = "random-small";

    private static final Logger log = LoggerFactory.getLogger(RandomSmallMovementStrategy.class);

    private final MouseController controller;
    private final RandomSmallConfig config;

    /**
     * Convenience constructor that uses {@link RandomSmallConfig#defaults()}.
     */
    public RandomSmallMovementStrategy(MouseController controller) {
        this(controller, RandomSmallConfig.defaults());
    }

    /**
     * Full constructor. Defensively normalises invalid ranges so a misconfigured
     * YAML file cannot cause a runtime exception inside
     * {@link java.util.concurrent.ThreadLocalRandom}.
     *
     * @param controller mouse-action provider
     * @param config     tunable knobs; {@code null} falls back to defaults
     */
    public RandomSmallMovementStrategy(MouseController controller, RandomSmallConfig config) {
        this.controller = controller;
        this.config = normalise(config == null ? RandomSmallConfig.defaults() : config);
    }

    /** Swap inverted bounds and clamp values that must be positive. */
    private static RandomSmallConfig normalise(RandomSmallConfig c) {
        int rMin = Math.max(1, Math.min(c.radiusMinPx(), c.radiusMaxPx()));
        int rMax = Math.max(1, Math.max(c.radiusMinPx(), c.radiusMaxPx()));
        int hops = Math.max(1, c.hopCount());
        long pMin = Math.max(0L, Math.min(c.hopPauseMinMs(), c.hopPauseMaxMs()));
        long pMax = Math.max(0L, Math.max(c.hopPauseMinMs(), c.hopPauseMaxMs()));
        long hold = Math.max(0L, c.holdMs());
        if (rMin != c.radiusMinPx() || rMax != c.radiusMaxPx()
                || hops != c.hopCount()
                || pMin != c.hopPauseMinMs() || pMax != c.hopPauseMaxMs()
                || hold != c.holdMs()) {
            log.warn("RandomSmallConfig contained invalid values — normalised to "
                    + "radius=[{},{}], hops={}, hopPause=[{},{}], hold={}",
                    rMin, rMax, hops, pMin, pMax, hold);
        }
        return new RandomSmallConfig(rMin, rMax, hops, pMin, pMax, hold);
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
        int radius = rng.nextInt(config.radiusMinPx(), config.radiusMaxPx() + 1);

        int dx = (int) Math.round(Math.cos(angle) * radius);
        int dy = (int) Math.round(Math.sin(angle) * radius);

        log.debug("Random-small move from ({}, {}) by ({}, {})", origin.x, origin.y, dx, dy);

        int hops = config.hopCount();

        // Step out in configurable hops so the motion looks less mechanical.
        for (int step = 1; step <= hops; step++) {
            int sx = origin.x + (int) Math.round((dx * step) / (double) hops);
            int sy = origin.y + (int) Math.round((dy * step) / (double) hops);
            controller.moveTo(sx, sy);
            controller.sleep(nextHopPause(rng));
        }

        controller.sleep(config.holdMs());

        // Return to origin in configurable hops.
        for (int step = hops - 1; step >= 0; step--) {
            int sx = origin.x + (int) Math.round((dx * step) / (double) hops);
            int sy = origin.y + (int) Math.round((dy * step) / (double) hops);
            controller.moveTo(sx, sy);
            controller.sleep(nextHopPause(rng));
        }
        // Belt-and-braces: snap back to exact origin.
        controller.moveTo(origin.x, origin.y);
    }

    private long nextHopPause(ThreadLocalRandom rng) {
        if (config.hopPauseMinMs() >= config.hopPauseMaxMs()) {
            return config.hopPauseMinMs();
        }
        return rng.nextLong(config.hopPauseMinMs(), config.hopPauseMaxMs() + 1);
    }
}
