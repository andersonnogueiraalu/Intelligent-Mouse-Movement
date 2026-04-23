package com.replit.mouseservice.config;

/** Configuration for user-activity detection. All values are milliseconds. */
public record DetectionConfig(
        long inactivityThreshold,
        long checkInterval
) {
    public static DetectionConfig defaults() {
        return new DetectionConfig(30_000L, 5_000L);
    }
}
