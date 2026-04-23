package com.replit.mouseservice.strategy;

import com.replit.mouseservice.action.MouseController;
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
 */
public final class HumanCurveStrategy implements MovementStrategy {

    public static final String NAME = "human-curve";

    private static final Logger log = LoggerFactory.getLogger(HumanCurveStrategy.class);

    private static final int MIN_RADIUS_PX = 15;
    private static final int MAX_RADIUS_PX = 25;
    private static final int MIN_STEPS = 18;
    private static final int MAX_STEPS = 28;
    private static final long MIN_STEP_PAUSE_MS = 8L;
    private static final long MAX_STEP_PAUSE_MS = 14L;
    private static final long DWELL_MIN_MS = 90L;
    private static final long DWELL_MAX_MS = 180L;
    /** Max perpendicular offset of a Bezier control point, as a fraction of segment length. */
    private static final double MAX_CURVATURE = 0.45;

    private final MouseController controller;

    public HumanCurveStrategy(MouseController controller) {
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

        int targetX = origin.x + (int) Math.round(Math.cos(angle) * radius);
        int targetY = origin.y + (int) Math.round(Math.sin(angle) * radius);

        log.debug("Human-curve move from ({}, {}) to ({}, {})",
                origin.x, origin.y, targetX, targetY);

        traceCurve(origin, new Point(targetX, targetY), rng);
        controller.sleep(rng.nextLong(DWELL_MIN_MS, DWELL_MAX_MS + 1));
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

        double maxOffset = length * MAX_CURVATURE;
        double offset1 = rng.nextDouble(-maxOffset, maxOffset);
        double offset2 = rng.nextDouble(-maxOffset, maxOffset);

        // Place control points at ~1/3 and ~2/3 along the line, then push
        // them sideways. This is a standard cubic-Bezier "arc" construction.
        double c1x = from.x + dx / 3.0 + px * offset1;
        double c1y = from.y + dy / 3.0 + py * offset1;
        double c2x = from.x + 2.0 * dx / 3.0 + px * offset2;
        double c2y = from.y + 2.0 * dy / 3.0 + py * offset2;

        int steps = rng.nextInt(MIN_STEPS, MAX_STEPS + 1);
        long stepPause = rng.nextLong(MIN_STEP_PAUSE_MS, MAX_STEP_PAUSE_MS + 1);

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
