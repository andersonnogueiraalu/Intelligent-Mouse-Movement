package com.replit.mouseservice.config;

import java.util.List;

/**
 * Configuration for the movement layer: which strategy to use, the
 * randomized scheduling window, and a subjective intensity hint.
 *
 * <p>When {@link #strategy()} is {@code "mixed"}, {@link #mix()} controls
 * which child strategies are eligible per cycle and their relative weights.
 * If {@code mix} is empty under {@code mixed}, the selector falls back to
 * an equal-weight rotation across all built-in strategies.
 *
 * <p>{@link #humanCurve()} exposes the tunable knobs of the
 * {@code human-curve} strategy (radius range, per-step pause range, dwell
 * range, and arc curvature) so users can dial the look up or down without
 * recompiling.
 */
public record MovementConfig(
        String strategy,
        IntervalConfig interval,
        String intensity,
        List<WeightedStrategy> mix,
        HumanCurveConfig humanCurve
) {
    public MovementConfig {
        mix = mix == null ? List.of() : List.copyOf(mix);
        humanCurve = humanCurve == null ? HumanCurveConfig.defaults() : humanCurve;
    }

    public static MovementConfig defaults() {
        return new MovementConfig(
                "micro-jitter",
                IntervalConfig.defaults(),
                "subtle",
                List.of(),
                HumanCurveConfig.defaults()
        );
    }

    public record IntervalConfig(long min, long max) {
        public static IntervalConfig defaults() {
            return new IntervalConfig(40_000L, 90_000L);
        }
    }

    /**
     * One entry in a mixed-strategy rotation. {@code weight} must be > 0;
     * weights are normalized at selection time, so any positive scale works
     * (e.g. {@code 1, 2, 1} or {@code 0.25, 0.5, 0.25} are equivalent).
     */
    public record WeightedStrategy(String name, double weight) {
    }

    /**
     * Tunable knobs for the {@code human-curve} strategy.
     *
     * <ul>
     *     <li>{@code radiusMinPx} / {@code radiusMaxPx} — bounds (px) on the
     *         random outbound distance.</li>
     *     <li>{@code stepPauseMinMs} / {@code stepPauseMaxMs} — bounds (ms)
     *         on the pause between Bezier samples; smaller values produce a
     *         faster sweep.</li>
     *     <li>{@code dwellMinMs} / {@code dwellMaxMs} — bounds (ms) on the
     *         pause at the apex before the inbound leg.</li>
     *     <li>{@code curvature} — max perpendicular offset of a Bezier
     *         control point as a fraction of segment length. {@code 0.0}
     *         is a dead-straight hop; values around {@code 0.45} give a
     *         pronounced human-looking arc.</li>
     * </ul>
     */
    public record HumanCurveConfig(
            int radiusMinPx,
            int radiusMaxPx,
            long stepPauseMinMs,
            long stepPauseMaxMs,
            long dwellMinMs,
            long dwellMaxMs,
            double curvature
    ) {
        public static HumanCurveConfig defaults() {
            return new HumanCurveConfig(15, 25, 8L, 14L, 90L, 180L, 0.45);
        }
    }
}
