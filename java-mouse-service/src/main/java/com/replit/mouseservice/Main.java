package com.replit.mouseservice;

import com.replit.mouseservice.config.AppConfig;
import com.replit.mouseservice.config.ConfigLoader;
import com.replit.mouseservice.config.ConfigValidationException;
import com.replit.mouseservice.config.LoggingConfigurer;
import com.replit.mouseservice.ui.AutostartManager;
import com.replit.mouseservice.ui.SystemTrayUi;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;

/**
 * Process entry point. Loads configuration, builds the service, and blocks
 * the main thread until a shutdown signal is received.
 */
public final class Main {

    private static final Logger log = LoggerFactory.getLogger(Main.class);

    private Main() {
    }

    public static void main(String[] args) {
        // Maintenance flag invoked by the MSI uninstaller (and usable manually):
        // removes the Start-with-Windows HKCU registry entry, then exits.
        // This is a no-op on non-Windows hosts.
        if (args.length > 0 && "--clean-autostart".equals(args[0])) {
            AutostartManager autostart = new AutostartManager();
            if (autostart.isSupported()) {
                boolean removed = autostart.disable();
                log.info("--clean-autostart: autostart entry {}.",
                        removed ? "removed" : "was not present or could not be removed");
            } else {
                log.info("--clean-autostart: not running on Windows, nothing to do.");
            }
            return;
        }

        AppConfig config;
        try {
            config = ConfigLoader.load();
        } catch (ConfigValidationException e) {
            log.error("Configuration is invalid — cannot start: {}", e.getMessage());
            System.exit(2);
            return;
        } catch (Exception e) {
            log.error("Failed to load configuration. Exiting.", e);
            System.exit(2);
            return;
        }

        // Apply logging config (level, file, max size) before doing anything noisy.
        LoggingConfigurer.apply(config.logging());

        log.info("Starting Intelligent Mouse Movement Service v{}", appVersion());

        applyAutostartPreference(config);

        MouseMovementService service = MouseMovementService.create(config);

        CountDownLatch shutdownLatch = new CountDownLatch(1);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("Shutdown signal received — stopping service.");
            service.stop();
            shutdownLatch.countDown();
        }, "mouse-service-shutdown"));

        Optional<SystemTrayUi> trayUi = Optional.empty();
        try {
            service.start();
            trayUi = SystemTrayUi.install(
                    service,
                    new File(config.logging().file()),
                    () -> {
                        service.stop();
                        shutdownLatch.countDown();
                    },
                    config.behavior().notifyOnStateChange(),
                    config.behavior().notifications(),
                    config.behavior().notificationThrottleMs(),
                    config.behavior().trayLabels()
            );
            // Block until the tray "Quit" or an OS shutdown signal fires.
            shutdownLatch.await();
            log.info("Shutdown latch released — exiting main loop.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.info("Main thread interrupted — stopping service and exiting.");
            service.stop();
        } catch (Exception e) {
            log.error("Fatal error while running service.", e);
            service.stop();
            trayUi.ifPresent(SystemTrayUi::uninstall);
            System.exit(1);
        }
        trayUi.ifPresent(SystemTrayUi::uninstall);

        // AWT keeps a non-daemon dispatch thread alive once the tray was
        // installed, so force a clean process exit after the latch released.
        if (trayUi.isPresent()) {
            System.exit(0);
        }
    }

    /**
     * Apply the {@code start_with_windows} config flag at startup.
     *
     * <p>The Windows Run-key registry entry is the source of truth for
     * autostart; the tray toggle writes directly to it and we deliberately
     * do <em>not</em> overwrite that user choice on every boot. The config
     * flag therefore acts as a one-way "force on" mechanism — useful for
     * fleet provisioning where the same {@code config.yaml} is shipped to
     * many machines — but a {@code false} value (the default) is treated
     * as "leave existing setting alone" rather than "disable".
     *
     * <p>To turn autostart off, untick the tray menu item.
     */
    private static void applyAutostartPreference(AppConfig config) {
        AutostartManager autostart = new AutostartManager();
        if (!autostart.isSupported()) {
            return;
        }
        if (!config.behavior().startWithWindows()) {
            // Respect whatever the user previously chose from the tray.
            return;
        }
        if (autostart.isEnabled()) {
            return;
        }
        String launcher = AutostartManager.detectLauncherCommand();
        log.info("Enabling Start-with-Windows from config for launcher: {}", launcher);
        autostart.enable(launcher);
    }

    private static String appVersion() {
        Package pkg = Main.class.getPackage();
        String version = pkg != null ? pkg.getImplementationVersion() : null;
        return version != null ? version : "dev";
    }
}
