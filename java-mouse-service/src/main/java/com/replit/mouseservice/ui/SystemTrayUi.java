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
 *
 * <p>All visible strings are driven by {@link BehaviorConfig.TrayLabels} so
 * users in non-English locales can translate the entire UI from {@code config.yaml}.
 *
 * <p>Active &lt;-&gt; Paused tray balloons are coalesced through a
 * {@link NotificationThrottle} so rapid input-driven flips don't spam the
 * user; the tooltip still updates in real time on every transition.
 */
public final class SystemTrayUi {

    private static final Logger log = LoggerFactory.getLogger(SystemTrayUi.class);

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
    private final BehaviorConfig.TrayLabels labels;
    private final NotificationThrottle notificationThrottle;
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
                         BehaviorConfig.NotificationMessages notificationMessages,
                         BehaviorConfig.TrayLabels labels,
                         NotificationThrottle notificationThrottle) {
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
        this.labels = labels;
        this.notificationThrottle = notificationThrottle;

        this.refreshTimer = new Timer(TOOLTIP_REFRESH_MS, e -> refresh());
        this.refreshTimer.setRepeats(true);

        this.stateListener = (previous, next) ->
                SwingUtilities.invokeLater(() -> onStateChanged(previous, next));
    }

    // ---- public install overloads ----------------------------------------

    /**
     * Try to install a tray icon with notification enabled, all default
     * labels, and the default notification throttle. Returns empty when no
     * tray is available (headless JVM, etc.).
     */
    public static Optional<SystemTrayUi> install(MouseMovementService service,
                                                 File logFile,
                                                 Runnable quitAction) {
        return install(service, logFile, quitAction, true,
                BehaviorConfig.NotificationMessages.defaults(),
                BehaviorConfig.DEFAULT_NOTIFICATION_THROTTLE_MS,
                BehaviorConfig.TrayLabels.defaults());
    }

    /**
     * Try to install a tray icon, controlling whether transition notifications
     * are shown and what text those notifications display. Uses default tray
     * labels (English) and the default notification throttle.
     */
    public static Optional<SystemTrayUi> install(MouseMovementService service,
                                                 File logFile,
                                                 Runnable quitAction,
                                                 boolean notifyOnStateChange,
                                                 BehaviorConfig.NotificationMessages messages) {
        return install(service, logFile, quitAction, notifyOnStateChange, messages,
                BehaviorConfig.DEFAULT_NOTIFICATION_THROTTLE_MS,
                BehaviorConfig.TrayLabels.defaults());
    }

    /**
     * Full install: notification toggle, notification text, the minimum gap
     * (ms) between consecutive Active &lt;-&gt; Paused tray balloons (a
     * throttle of {@code 0} disables coalescing), and fully configurable
     * tray labels.
     */
    public static Optional<SystemTrayUi> install(MouseMovementService service,
                                                 File logFile,
                                                 Runnable quitAction,
                                                 boolean notifyOnStateChange,
                                                 BehaviorConfig.NotificationMessages messages,
                                                 long notificationThrottleMs,
                                                 BehaviorConfig.TrayLabels trayLabels) {
        if (GraphicsEnvironmentChecker.isHeadless()) {
            log.info("Headless JVM detected — skipping system tray UI.");
            return Optional.empty();
        }
        if (!SystemTray.isSupported()) {
            log.info("SystemTray is not supported on this platform — skipping tray UI.");
            return Optional.empty();
        }

        BehaviorConfig.TrayLabels lbls = trayLabels != null
                ? trayLabels : BehaviorConfig.TrayLabels.defaults();

        SystemTray tray = SystemTray.getSystemTray();
        Image icon = renderIcon((int) tray.getTrayIconSize().getWidth());

        AutostartManager autostart = new AutostartManager();

        PopupMenu menu = new PopupMenu();
        MenuItem pauseResume = new MenuItem(lbls.menuPause());
        MenuItem openLog = new MenuItem(lbls.menuOpenLog());
        CheckboxMenuItem startWithWindows = new CheckboxMenuItem(lbls.menuStartWithWindows());
        startWithWindows.setEnabled(autostart.isSupported());
        startWithWindows.setState(autostart.isEnabled());
        MenuItem quit = new MenuItem(lbls.menuQuit());
        menu.add(pauseResume);
        menu.add(openLog);
        menu.addSeparator();
        menu.add(startWithWindows);
        menu.addSeparator();
        menu.add(quit);

        TrayIcon trayIcon = new TrayIcon(icon, lbls.appName(), menu);
        trayIcon.setImageAutoSize(true);

        BehaviorConfig.NotificationMessages msgs = messages != null
                ? messages : BehaviorConfig.NotificationMessages.defaults();

        SystemTrayUi ui = new SystemTrayUi(
                service, logFile, quitAction, tray, trayIcon,
                pauseResume, startWithWindows, autostart, notifyOnStateChange,
                msgs, lbls, new NotificationThrottle(notificationThrottleMs));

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

    // --- state-change notifications ------------------------------------------

    void onStateChanged(ServiceState previous, ServiceState next) {
        refresh();
        if (!notifyOnStateChange) {
            return;
        }
        if (!isActivePausedFlip(previous, next)) {
            return;
        }
        // Coalesce rapid flips so the user doesn't get a stream of toasts when
        // they keep tapping input. The tooltip is still updated above on every
        // transition via refresh().
        if (!notificationThrottle.tryNotify()) {
            log.debug("Suppressing {} -> {} tray notification (within {}ms throttle window).",
                    previous, next, notificationThrottle.throttleMs());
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
            default -> { /* unreachable */ }
        }
    }

    private static boolean isActivePausedFlip(ServiceState previous, ServiceState next) {
        return (previous == ServiceState.ACTIVE && next == ServiceState.PAUSED)
                || (previous == ServiceState.PAUSED && next == ServiceState.ACTIVE);
    }

    // --- menu actions --------------------------------------------------------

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
        autostartItem.setState(autostartManager.isEnabled());
        if (!ok) {
            String body = desired
                    ? labels.autostartEnableFailure()
                    : labels.autostartDisableFailure();
            trayIcon.displayMessage(labels.appName(), body, TrayIcon.MessageType.WARNING);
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

    // --- tooltip / label refresh --------------------------------------------

    void refresh() {
        ServiceState state = service.currentState();
        trayIcon.setToolTip(labels.appName() + " — " + describeState(state));
        switch (state) {
            case ACTIVE  -> pauseResumeItem.setLabel(labels.menuPause());
            case PAUSED  -> pauseResumeItem.setLabel(labels.menuResume());
            case STOPPED -> pauseResumeItem.setLabel(labels.menuStopped());
        }
    }

    String describeState(ServiceState state) {
        return switch (state) {
            case ACTIVE  -> labels.stateActive();
            case PAUSED  -> labels.statePaused();
            case STOPPED -> labels.stateStopped();
        };
    }

    // --- icon rendering -----------------------------------------------------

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
