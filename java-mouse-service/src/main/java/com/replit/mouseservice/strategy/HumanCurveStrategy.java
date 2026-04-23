package com.replit.mouseservice.strategy;

import com.replit.mouseservice.action.MouseController;
import com.replit.mouseservice.config.MovementConfig.HumanCurveConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Point;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Human-like movement strategy. Traces a cubic Bezier curve from the
 * current cursor location to a randomly chosen nearby point and back,
 * sampling positions on an eased timing curve (ease-in-out) so that the
 * cursor accelerates out of rest and decelerates into the target — the
 * way a real hand moves.
 *
 * <p>The two interior Bezier control points are jittered perpendicular
 * to the straight-line path, which gives the trajectory a gentle arc
 * instead of a dead-straight hop. After the outbound sweep the strategy
 * pauses briefly (as a human would when arriving at a target) and then
 * traces a fresh, independently-randomised return curve so the inbound
 * leg never looks like a mirrored playback of the outbound one.
 *
 * <p>The cursor is always snapped back to the exact origin at the end of
 * a cycle so accumulated rounding error cannot drift the pointer over
 * thousands of executions.
 *
 * <p>Radius range, per-step pause range, dwell range, and curvature are
 * supplied via {@link HumanCurveConfig} so users can tune the look from
 * the YAML config without recompiling.
 */
public final class HumanCurveStrategy implements MovementStrategy {

    public static final String NAME = "human-curve";

    private static final Logger log = LoggerFactory.getLogger(HumanCurveStrategy.class);

    // Step count is intentionally NOT exposed: it controls sampling density
    // along the Bezier, not the visible "look" of the movement.
    private static final int MIN_STEPS = 18;
    private static final int MAX_STEPS = 28;

    private final MouseController controller;
    private final int minRadiusPx;
    private final int maxRadiusPx;
    private final long minStepPauseMs;
    private final long maxStepPauseMs;
    private final long dwellMinMs;
    private final long dwellMaxMs;
    private final double maxCurvature;

    public HumanCurveStrategy(MouseController controller) {
        this(controller, HumanCurveConfig.defaults());
    }

    public HumanCurveStrategy(MouseController controller, HumanCurveConfig config) {
        this.controller = controller;
        HumanCurveConfig safe = config == null ? HumanCurveConfig.defaults() : config;

        // Defensive normalisation: ThreadLocalRandom requires min < max for
        // its bounded variants. Swap inverted ranges and floor at sensible
        // minima so a typo in YAML can't crash the movement loop. (A
        // separate task owns "reject nonsensical timing values up-front".)
        this.minRadiusPx = Math.max(1, Math.min(safe.radiusMinPx(), safe.radiusMaxPx()));
        this.maxRadiusPx = Math.max(this.minRadiusPx, Math.max(safe.radiusMinPx(), safe.radiusMaxPx()));
        this.minStepPauseMs = Math.max(1L, Math.min(safe.stepPauseMinMs(), safe.stepPauseMaxMs()));
        this.maxStepPauseMs = Math.max(this.minStepPauseMs, Math.max(safe.stepPauseMinMs(), safe.stepPauseMaxMs()));
        this.dwellMinMs = Math.max(0L, Math.min(safe.dwellMinMs(), safe.dwellMaxMs()));
        this.dwellMaxMs = Math.max(this.dwellMinMs, Math.max(safe.dwellMinMs(), safe.dwellMaxMs()));
        this.maxCurvature = Math.max(0.0, safe.curvature());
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
        int radius = minRadiusPx == maxRadiusPx
                ? minRadiusPx
                : rng.nextInt(minRadiusPx, maxRadiusPx + 1);

        int targetX = origin.x + (int) Math.round(Math.cos(angle) * radius);
        int targetY = origin.y + (int) Math.round(Math.sin(angle) * radius);

        log.debug("Human-curve move from ({}, {}) to ({}, {})",
                origin.x, origin.y, targetX, targetY);

        traceCurve(origin, new Point(targetX, targetY), rng);
        controller.sleep(dwellMinMs == dwellMaxMs
                ? dwellMinMs
                : rng.nextLong(dwellMinMs, dwellMaxMs + 1));
        traceCurve(new Point(targetX, targetY), origin, rng);

        // Belt-and-braces: snap back to exact origin to defeat rounding drift.
        controller.moveTo(origin.x, origin.y);
    }

    private void traceCurve(Point from, Point to, ThreadLocalRandom rng) {
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double length = Math.hypot(dx, dy);

        // Perpendicular unit vector for arching the path.
        double px = length == 0 ? 0 : -dy / length;
        double py = length == 0 ? 0 : dx / length;

        double maxOffset = length * maxCurvature;
        double offset1 = maxOffset > 0 ? rng.nextDouble(-maxOffset, maxOffset) : 0.0;
        double offset2 = maxOffset > 0 ? rng.nextDouble(-maxOffset, maxOffset) : 0.0;

        // Place control points at ~1/3 and ~2/3 along the line, then push
        // them sideways. This is a standard cubic-Bezier "arc" construction.
        double c1x = from.x + dx / 3.0 + px * offset1;
        double c1y = from.y + dy / 3.0 + py * offset1;
        double c2x = from.x + 2.0 * dx / 3.0 + px * offset2;
        double c2y = from.y + 2.0 * dy / 3.0 + py * offset2;

        int steps = rng.nextInt(MIN_STEPS, MAX_STEPS + 1);
        long stepPause = minStepPauseMs == maxStepPauseMs
                ? minStepPauseMs
                : rng.nextLong(minStepPauseMs, maxStepPauseMs + 1);

        int lastX = Integer.MIN_VALUE;
        int lastY = Integer.MIN_VALUE;
        for (int i = 1; i <= steps; i++) {
            double progress = (double) i / steps;
            double eased = easeInOutCubic(progress);
            double[] xy = cubicBezier(eased, from.x, from.y, c1x, c1y, c2x, c2y, to.x, to.y);
            int sx = (int) Math.round(xy[0]);
            int sy = (int) Math.round(xy[1]);
            if (sx == lastX && sy == lastY) {
                // Skip duplicate pixels so we don't burn sleep cycles standing still.
                continue;
            }
            controller.moveTo(sx, sy);
            controller.sleep(stepPause);
            lastX = sx;
            lastY = sy;
        }
        // Guarantee we land exactly on the requested endpoint.
        controller.moveTo(to.x, to.y);
    }

    private static double[] cubicBezier(double t,
                                        double x0, double y0,
                                        double x1, double y1,
                                        double x2, double y2,
                                        double x3, double y3) {
        double u = 1.0 - t;
        double b0 = u * u * u;
        double b1 = 3.0 * u * u * t;
        double b2 = 3.0 * u * t * t;
        double b3 = t * t * t;
        double x = b0 * x0 + b1 * x1 + b2 * x2 + b3 * x3;
        double y = b0 * y0 + b1 * y1 + b2 * y2 + b3 * y3;
        return new double[]{x, y};
    }

    /** Standard ease-in-out cubic — slow start, fast middle, slow finish. */
    private static double easeInOutCubic(double t) {
        return t < 0.5
                ? 4.0 * t * t * t
                : 1.0 - Math.pow(-2.0 * t + 2.0, 3) / 2.0;
    }
}
