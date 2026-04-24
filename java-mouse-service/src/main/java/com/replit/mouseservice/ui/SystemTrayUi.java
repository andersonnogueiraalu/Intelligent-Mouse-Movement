package com.replit.mouseservice.ui;

import com.replit.mouseservice.MouseMovementService;
import com.replit.mouseservice.config.BehaviorConfig;
import com.replit.mouseservice.state.ServiceState;
import com.replit.mouseservice.state.ServiceStateManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.AWTException;
import java.awt.CheckboxMenuItem;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Optional;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Windows-style system tray icon for the mouse service.
 *
 * <p>Provides a right-click menu (Pause/Resume, Open log file, Quit) and a
 * tooltip that reflects the live {@link ServiceState}. Falls back to a no-op
 * when the host JVM has no graphical environment or no tray support — the
 * service still runs headlessly in that case.
 */
public final class SystemTrayUi {

    private static final Logger log = LoggerFactory.getLogger(SystemTrayUi.class);

    private static final String APP_NAME = "Intelligent Mouse Service";
    private static final int TOOLTIP_REFRESH_MS = 1_000;

    private final MouseMovementService service;
    private final File logFile;
    private final Runnable quitAction;
    private final SystemTray tray;
    private final TrayIcon trayIcon;
    private final MenuItem pauseResumeItem;
    private final CheckboxMenuItem autostartItem;
    private final AutostartManager autostartManager;
    private final Timer refreshTimer;
    private final boolean notifyOnStateChange;
    private final BehaviorConfig.NotificationMessages notificationMessages;
    private final ServiceStateManager.StateChangeListener stateListener;

    private SystemTrayUi(MouseMovementService service,
                         File logFile,
                         Runnable quitAction,
                         SystemTray tray,
                         TrayIcon trayIcon,
                         MenuItem pauseResumeItem,
                         CheckboxMenuItem autostartItem,
                         AutostartManager autostartManager,
                         boolean notifyOnStateChange,
                         BehaviorConfig.NotificationMessages notificationMessages) {
        this.service = service;
        this.logFile = logFile;
        this.quitAction = quitAction;
        this.tray = tray;
        this.trayIcon = trayIcon;
        this.pauseResumeItem = pauseResumeItem;
        this.autostartItem = autostartItem;
        this.autostartManager = autostartManager;
        this.notifyOnStateChange = notifyOnStateChange;
        this.notificationMessages = notificationMessages;

        this.refreshTimer = new Timer(TOOLTIP_REFRESH_MS, e -> refresh());
        this.refreshTimer.setRepeats(true);

        this.stateListener = (previous, next) ->
                SwingUtilities.invokeLater(() -> onStateChanged(previous, next));
    }

    /**
     * Try to install a tray icon. Returns empty when no tray is available
     * (headless JVM, unsupported platform, etc.) — callers should treat this
     * as non-fatal.
     */
    public static Optional<SystemTrayUi> install(MouseMovementService service,
                                                 File logFile,
                                                 Runnable quitAction) {
        return install(service, logFile, quitAction, true,
                BehaviorConfig.NotificationMessages.defaults());
    }

    /**
     * Try to install a tray icon, controlling whether transition notifications
     * (Active &lt;-&gt; Paused balloons/toasts) are shown and what text those
     * notifications display.
     */
    public static Optional<SystemTrayUi> install(MouseMovementService service,
                                                 File logFile,
                                                 Runnable quitAction,
                                                 boolean notifyOnStateChange,
                                                 BehaviorConfig.NotificationMessages messages) {
        if (GraphicsEnvironmentChecker.isHeadless()) {
            log.info("Headless JVM detected — skipping system tray UI.");
            return Optional.empty();
        }
        if (!SystemTray.isSupported()) {
            log.info("SystemTray is not supported on this platform — skipping tray UI.");
            return Optional.empty();
        }

        SystemTray tray = SystemTray.getSystemTray();
        Image icon = renderIcon((int) tray.getTrayIconSize().getWidth());

        AutostartManager autostart = new AutostartManager();

        PopupMenu menu = new PopupMenu();
        MenuItem pauseResume = new MenuItem("Pause");
        MenuItem openLog = new MenuItem("Open log file");
        CheckboxMenuItem startWithWindows = new CheckboxMenuItem("Start with Windows");
        startWithWindows.setEnabled(autostart.isSupported());
        startWithWindows.setState(autostart.isEnabled());
        MenuItem quit = new MenuItem("Quit");
        menu.add(pauseResume);
        menu.add(openLog);
        menu.addSeparator();
        menu.add(startWithWindows);
        menu.addSeparator();
        menu.add(quit);

        TrayIcon trayIcon = new TrayIcon(icon, APP_NAME, menu);
        trayIcon.setImageAutoSize(true);

        SystemTrayUi ui = new SystemTrayUi(
                service, logFile, quitAction, tray, trayIcon,
                pauseResume, startWithWindows, autostart, notifyOnStateChange,
                messages == null ? BehaviorConfig.NotificationMessages.defaults() : messages);

        pauseResume.addActionListener(e -> ui.togglePauseResume());
        openLog.addActionListener(e -> ui.openLogFile());
        startWithWindows.addItemListener(e -> ui.toggleAutostart(startWithWindows.getState()));
        quit.addActionListener(e -> ui.quit());

        try {
            tray.add(trayIcon);
        } catch (AWTException e) {
            log.warn("Failed to register system tray icon — continuing without UI.", e);
            return Optional.empty();
        }

        ui.refresh();
        ui.refreshTimer.start();
        service.addStateChangeListener(ui.stateListener);
        log.info("System tray icon installed (notifications {}).",
                notifyOnStateChange ? "enabled" : "disabled");
        return Optional.of(ui);
    }

    /** Remove the tray icon and stop the refresh timer. Safe to call twice. */
    public void uninstall() {
        refreshTimer.stop();
        service.removeStateChangeListener(stateListener);
        tray.remove(trayIcon);
        log.debug("System tray icon removed.");
    }

    // --- state-change notifications -------------------------------------

    void onStateChanged(ServiceState previous, ServiceState next) {
        refresh();
        if (!notifyOnStateChange) {
            return;
        }
        // Only notify on Active <-> Paused flips. Startup/shutdown transitions
        // (anything involving STOPPED) are intentionally silent.
        if (!isActivePausedFlip(previous, next)) {
            return;
        }
        switch (next) {
            case PAUSED -> trayIcon.displayMessage(
                    notificationMessages.title(),
                    notificationMessages.pausedBody(),
                    TrayIcon.MessageType.INFO);
            case ACTIVE -> trayIcon.displayMessage(
                    notificationMessages.title(),
                    notificationMessages.activeBody(),
                    TrayIcon.MessageType.INFO);
            default -> { /* unreachable given the guard above */ }
        }
    }

    private static boolean isActivePausedFlip(ServiceState previous, ServiceState next) {
        return (previous == ServiceState.ACTIVE && next == ServiceState.PAUSED)
                || (previous == ServiceState.PAUSED && next == ServiceState.ACTIVE);
    }

    // --- menu actions ----------------------------------------------------

    void togglePauseResume() {
        ServiceState state = service.currentState();
        if (state == ServiceState.STOPPED) {
            log.debug("Pause/Resume clicked while STOPPED — ignoring.");
            return;
        }
        if (state == ServiceState.ACTIVE) {
            service.pause();
        } else {
            service.resume();
        }
        refresh();
    }

    void toggleAutostart(boolean desired) {
        if (!autostartManager.isSupported()) {
            log.info("Start-with-Windows toggled on a non-Windows host — ignoring.");
            autostartItem.setState(false);
            return;
        }
        boolean ok = desired
                ? autostartManager.enable(AutostartManager.detectLauncherCommand())
                : autostartManager.disable();
        // Reflect the actual state back into the UI (in case the reg call failed).
        autostartItem.setState(autostartManager.isEnabled());
        if (!ok) {
            trayIcon.displayMessage(
                    APP_NAME,
                    "Could not " + (desired ? "enable" : "disable")
                            + " Start with Windows. See log file for details.",
                    TrayIcon.MessageType.WARNING);
        }
    }

    void openLogFile() {
        if (logFile == null) {
            log.warn("No log file path configured — cannot open.");
            return;
        }
        if (!logFile.exists()) {
            log.warn("Log file {} does not exist yet — cannot open.", logFile.getAbsolutePath());
            return;
        }
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            log.warn("Desktop.open is not supported on this platform — cannot open log file.");
            return;
        }
        try {
            Desktop.getDesktop().open(logFile);
            log.info("Opened log file {} via desktop handler.", logFile.getAbsolutePath());
        } catch (IOException e) {
            log.warn("Failed to open log file {}.", logFile.getAbsolutePath(), e);
        }
    }

    void quit() {
        log.info("Quit requested from system tray.");
        try {
            quitAction.run();
        } finally {
            uninstall();
        }
    }

    // --- tooltip / label refresh ----------------------------------------

    void refresh() {
        ServiceState state = service.currentState();
        trayIcon.setToolTip(APP_NAME + " — " + describe(state));
        switch (state) {
            case ACTIVE -> pauseResumeItem.setLabel("Pause");
            case PAUSED -> pauseResumeItem.setLabel("Resume");
            case STOPPED -> pauseResumeItem.setLabel("Stopped");
        }
    }

    private static String describe(ServiceState state) {
        return switch (state) {
            case ACTIVE -> "Active";
            case PAUSED -> "Paused";
            case STOPPED -> "Stopped";
        };
    }

    // --- icon rendering --------------------------------------------------

    private static Image renderIcon(int size) {
        int s = Math.max(size, 16);
        BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(new Color(33, 150, 243));
            g.fillRoundRect(0, 0, s, s, s / 4, s / 4);
            g.setColor(Color.WHITE);
            int fontSize = Math.max(8, (int) (s * 0.7));
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, fontSize));
            String label = "M";
            int textWidth = g.getFontMetrics().stringWidth(label);
            int ascent = g.getFontMetrics().getAscent();
            int descent = g.getFontMetrics().getDescent();
            int x = (s - textWidth) / 2;
            int y = (s - (ascent + descent)) / 2 + ascent;
            g.drawString(label, x, y);
        } finally {
            g.dispose();
        }
        return img;
    }

    /** Indirection to make headless-detection mockable in tests. */
    static final class GraphicsEnvironmentChecker {
        static boolean isHeadless() {
            return java.awt.GraphicsEnvironment.isHeadless();
        }
    }
}
