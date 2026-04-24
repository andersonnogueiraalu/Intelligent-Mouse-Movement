package com.replit.mouseservice.config;

/**
 * Thrown by {@link ConfigLoader} when a configuration value is semantically
 * invalid and cannot be corrected by clamping (e.g. {@code min > max} for a
 * range field, where there is no meaningful default to fall back to).
 *
 * <p>The message always names the YAML key(s) involved so the operator knows
 * exactly which line in {@code config.yaml} needs fixing.
 */
public class ConfigValidationException extends RuntimeException {

    public ConfigValidationException(String message) {
        super(message);
    }
}
