package com.replit.mouseservice;

import com.replit.mouseservice.config.AppConfig;
import com.replit.mouseservice.config.ConfigLoader;
import com.replit.mouseservice.config.LoggingConfigurer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Process entry point. Loads configuration, builds the service, and blocks
 * the main thread until a shutdown signal is received.
 */
public final class Main {

    private static final Logger log = LoggerFactory.getLogger(Main.class);

    private Main() {
    }

    public static void main(String[] args) {
        AppConfig config;
        try {
            config = ConfigLoader.load();
        } catch (Exception e) {
            log.error("Failed to load configuration. Exiting.", e);
            System.exit(2);
            return;
        }

        // Apply logging config (level, file, max size) before doing anything noisy.
        LoggingConfigurer.apply(config.logging());

        log.info("Starting Intelligent Mouse Movement Service v{}", appVersion());

        MouseMovementService service = MouseMovementService.create(config);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("Shutdown signal received — stopping service.");
            service.stop();
        }, "mouse-service-shutdown"));

        try {
            service.start();
            // Block forever; the scheduler runs on its own threads.
            Thread.currentThread().join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.info("Main thread interrupted — exiting.");
        } catch (Exception e) {
            log.error("Fatal error while running service.", e);
            service.stop();
            System.exit(1);
        }
    }

    private static String appVersion() {
        Package pkg = Main.class.getPackage();
        String version = pkg != null ? pkg.getImplementationVersion() : null;
        return version != null ? version : "dev";
    }
}
