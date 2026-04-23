package com.replit.mouseservice.config;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LoggingConfigurerTest {

    @AfterEach
    void restoreDefaults() {
        // Restore default logging config so other tests aren't affected.
        LoggingConfigurer.apply(LoggingConfig.defaults());
    }

    @Test
    void appliesConfiguredRootLevel() {
        LoggingConfigurer.apply(new LoggingConfig("DEBUG", "test-app.log", "5MB"));

        LoggerContext ctx = (LoggerContext) LoggerFactory.getILoggerFactory();
        ch.qos.logback.classic.Logger root =
                ctx.getLogger(Logger.ROOT_LOGGER_NAME);

        assertEquals(Level.DEBUG, root.getLevel(),
                "Root level should reflect LoggingConfig.level()");
        assertEquals("test-app.log", System.getProperty("LOG_FILE"));
        assertEquals("5MB", System.getProperty("LOG_MAX_SIZE"));
    }

    @Test
    void warningLevelIsRespected() {
        LoggingConfigurer.apply(new LoggingConfig("WARN", "warn.log", "1MB"));

        LoggerContext ctx = (LoggerContext) LoggerFactory.getILoggerFactory();
        ch.qos.logback.classic.Logger root =
                ctx.getLogger(Logger.ROOT_LOGGER_NAME);

        assertEquals(Level.WARN, root.getLevel());
    }
}
