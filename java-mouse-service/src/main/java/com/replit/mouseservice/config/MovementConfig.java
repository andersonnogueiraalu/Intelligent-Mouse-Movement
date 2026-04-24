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
        HumanCurveConfig humanCurve,
        RandomSmallConfig randomSmall
) {
    public MovementConfig {
        mix = mix == null ? List.of() : List.copyOf(mix);
        humanCurve = humanCurve == null ? HumanCurveConfig.defaults() : humanCurve;
        randomSmall = randomSmall == null ? RandomSmallConfig.defaults() : randomSmall;
    }

    public static MovementConfig defaults() {
        return new MovementConfig(
                "micro-jitter",
                IntervalConfig.defaults(),
                "subtle",
                List.of(),
                HumanCurveConfig.defaults(),
                RandomSmallConfig.defaults()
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
     * Tunable knobs for the {@code random-small} strategy.
     *
     * <ul>
     *     <li>{@code radiusMinPx} / {@code radiusMaxPx} — bounds (px) on the
     *         random hop distance from the resting cursor position.</li>
     *     <li>{@code hopCount} — number of incremental steps taken both
     *         outbound and inbound per cycle. Higher values produce smoother,
     *         slower motion.</li>
     *     <li>{@code hopPauseMinMs} / {@code hopPauseMaxMs} — bounds (ms)
     *         on the randomised pause between each step. Smaller values
     *         produce a faster sweep.</li>
     *     <li>{@code holdMs} — pause (ms) at the apex before returning to
     *         origin.</li>
     * </ul>
     */
    public record RandomSmallConfig(
            int radiusMinPx,
            int radiusMaxPx,
            int hopCount,
            long hopPauseMinMs,
            long hopPauseMaxMs,
            long holdMs
    ) {
        public static RandomSmallConfig defaults() {
            return new RandomSmallConfig(5, 10, 3, 20L, 20L, 150L);
        }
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

    /**
     * Named presets for the {@code random-small} strategy.  A preset sets all
     * six sub-keys at once; any sub-key specified explicitly in the YAML
     * still overrides the preset value.
     *
     * <p>YAML usage:
     * <pre>{@code
     * movement:
     *   random_small:
     *     preset: balanced      # subtle | balanced | lively
     *     hold_ms: 200          # optional override — wins over the preset
     * }</pre>
     */
    public enum RandomSmallPreset {

        /** Tiny, near-invisible nudges with a gentle pace. */
        SUBTLE  (new RandomSmallConfig(2,  5, 2, 30L, 30L, 100L)),

        /**
         * Moderate hops and pace — equivalent to the hard-coded defaults.
         * This is the default when no {@code preset} key is specified.
         */
        BALANCED(new RandomSmallConfig(5, 10, 3, 20L, 20L, 150L)),

        /** Bigger, brisker hops — clearly a cursor moving with intent. */
        LIVELY  (new RandomSmallConfig(10, 20, 5, 10L, 25L, 80L));

        private final RandomSmallConfig config;

        RandomSmallPreset(RandomSmallConfig config) {
            this.config = config;
        }

        /** The full {@link RandomSmallConfig} this preset expands to. */
        public RandomSmallConfig config() {
            return config;
        }

        /**
         * Resolves a preset by case-insensitive name, or returns {@code null}
         * if the name is not recognized.
         */
        public static RandomSmallPreset fromName(String name) {
            String normalized = name.strip().toLowerCase(java.util.Locale.ROOT);
            for (RandomSmallPreset preset : values()) {
                if (preset.name().toLowerCase(java.util.Locale.ROOT).equals(normalized)) {
                    return preset;
                }
            }
            return null;
        }
    }

    /**
     * Named presets for the {@code human-curve} strategy.  A preset sets all
     * seven sub-keys at once; any sub-key specified explicitly in the YAML
     * still overrides the preset value.
     *
     * <p>YAML usage:
     * <pre>{@code
     * movement:
     *   human_curve:
     *     preset: subtle        # subtle | balanced | lively
     *     curvature: 0.35       # optional override — wins over the preset
     * }</pre>
     */
    public enum HumanCurvePreset {

        /** Smaller, slower, nearly straight — almost invisible. */
        SUBTLE  (new HumanCurveConfig(8,  14, 12L, 20L, 120L, 240L, 0.2)),

        /**
         * Moderate arc and pace — equivalent to the hard-coded defaults.
         * This is the default when no {@code preset} key is specified.
         */
        BALANCED(new HumanCurveConfig(15, 25,  8L, 14L,  90L, 180L, 0.45)),

        /** Bigger, snappier, strongly curved — clearly human-looking. */
        LIVELY  (new HumanCurveConfig(25, 45,  4L,  8L,  60L, 120L, 0.7));

        private final HumanCurveConfig config;

        HumanCurvePreset(HumanCurveConfig config) {
            this.config = config;
        }

        /** The full {@link HumanCurveConfig} this preset expands to. */
        public HumanCurveConfig config() {
            return config;
        }

        /**
         * Resolves a preset by case-insensitive name, or returns {@code null}
         * if the name is not recognized.
         */
        public static HumanCurvePreset fromName(String name) {
            String normalized = name.strip().toLowerCase(java.util.Locale.ROOT);
            for (HumanCurvePreset preset : values()) {
                if (preset.name().toLowerCase(java.util.Locale.ROOT).equals(normalized)) {
                    return preset;
                }
            }
            return null;
        }
    }
}
