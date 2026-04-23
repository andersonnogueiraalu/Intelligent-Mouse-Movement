package com.replit.mouseservice.config;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.core.joran.spi.JoranException;
import ch.qos.logback.core.util.StatusPrinter2;
import org.slf4j.LoggerFactory;

import java.net.URL;

/**
 * Bridges {@link LoggingConfig} into Logback at runtime.
 *
 * <p>Logback initialises lazily on first logger use and reads its
 * configuration from {@code logback.xml} on the classpath. Our
 * {@code logback.xml} parameterises the root level, file path, and max
 * file size via the {@code LOG_LEVEL}, {@code LOG_FILE}, and
 * {@code LOG_MAX_SIZE} properties. {@link #apply(LoggingConfig)} sets
 * those system properties from the loaded application config and resets
 * the Logback context so the new values take effect immediately,
 * regardless of whether a logger has already been touched.
 */
public final class LoggingConfigurer {

    private static final String CONFIG_RESOURCE = "logback.xml";

    private LoggingConfigurer() {
    }

    public static void apply(LoggingConfig cfg) {
        if (cfg == null) {
            return;
        }
        if (cfg.level() != null && !cfg.level().isBlank()) {
            System.setProperty("LOG_LEVEL", cfg.level().trim());
        }
        if (cfg.file() != null && !cfg.file().isBlank()) {
            System.setProperty("LOG_FILE", cfg.file().trim());
        }
        if (cfg.maxSize() != null && !cfg.maxSize().isBlank()) {
            System.setProperty("LOG_MAX_SIZE", cfg.maxSize().trim());
        }

        LoggerContext ctx = (LoggerContext) LoggerFactory.getILoggerFactory();
        ctx.reset();

        JoranConfigurator configurator = new JoranConfigurator();
        configurator.setContext(ctx);
        try {
            URL resource = LoggingConfigurer.class.getClassLoader().getResource(CONFIG_RESOURCE);
            if (resource != null) {
                configurator.doConfigure(resource);
            }
        } catch (JoranException e) {
            // Surface configuration errors to stderr; logging itself is broken at this point.
            new StatusPrinter2().printInCaseOfErrorsOrWarnings(ctx);
        }
        new StatusPrinter2().printInCaseOfErrorsOrWarnings(ctx);
    }
}
