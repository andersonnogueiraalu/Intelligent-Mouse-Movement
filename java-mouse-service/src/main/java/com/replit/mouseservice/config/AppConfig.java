package com.replit.mouseservice.config;

/**
 * Top-level immutable configuration record. Composed of nested config
 * records for each architectural concern.
 */
public record AppConfig(
        MovementConfig movement,
        DetectionConfig detection,
        LoggingConfig logging,
        BehaviorConfig behavior
) {
    public static AppConfig defaults() {
        return new AppConfig(
                MovementConfig.defaults(),
                DetectionConfig.defaults(),
                LoggingConfig.defaults(),
                BehaviorConfig.defaults()
        );
    }
}
