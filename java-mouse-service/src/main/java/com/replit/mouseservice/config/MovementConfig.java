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
 */
public record MovementConfig(
        String strategy,
        IntervalConfig interval,
        String intensity,
        List<WeightedStrategy> mix
) {
    public MovementConfig {
        mix = mix == null ? List.of() : List.copyOf(mix);
    }

    public static MovementConfig defaults() {
        return new MovementConfig(
                "micro-jitter",
                IntervalConfig.defaults(),
                "subtle",
                List.of()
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
}
