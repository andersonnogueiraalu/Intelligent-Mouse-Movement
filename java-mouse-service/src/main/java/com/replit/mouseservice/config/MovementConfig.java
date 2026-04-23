package com.replit.mouseservice.config;

/**
 * Configuration for the movement layer: which strategy to use, the
 * randomized scheduling window, and a subjective intensity hint.
 */
public record MovementConfig(
        String strategy,
        IntervalConfig interval,
        String intensity
) {
    public static MovementConfig defaults() {
        return new MovementConfig(
                "micro-jitter",
                IntervalConfig.defaults(),
                "subtle"
        );
    }

    public record IntervalConfig(long min, long max) {
        public static IntervalConfig defaults() {
            return new IntervalConfig(40_000L, 90_000L);
        }
    }
}
