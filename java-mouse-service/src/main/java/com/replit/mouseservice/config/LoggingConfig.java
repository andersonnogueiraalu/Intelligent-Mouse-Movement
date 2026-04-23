package com.replit.mouseservice.config;

/** Logging configuration mirrored into Logback at startup. */
public record LoggingConfig(
        String level,
        String file,
        String maxSize
) {
    public static LoggingConfig defaults() {
        return new LoggingConfig("INFO", "mouse-service.log", "10MB");
    }
}
