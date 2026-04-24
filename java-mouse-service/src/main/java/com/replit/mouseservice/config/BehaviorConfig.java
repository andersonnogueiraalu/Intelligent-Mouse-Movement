package com.replit.mouseservice.config;

/** High-level behavioural toggles. */
public record BehaviorConfig(
        boolean pauseOnUserInput,
        boolean autoStart,
        boolean notifyOnStateChange,
        boolean startWithWindows,
        long notificationThrottleMs,
        NotificationMessages notifications,
        TrayLabels trayLabels
) {
    /**
     * Default minimum gap between consecutive Active &lt;-&gt; Paused tray
     * notifications. Chosen to keep a user who taps the keyboard every few
     * seconds from getting a stream of toasts while still surfacing the next
     * genuine transition reasonably quickly.
     */
    public static final long DEFAULT_NOTIFICATION_THROTTLE_MS = 30_000L;

    public static BehaviorConfig defaults() {
        return new BehaviorConfig(
                true, true, true, false,
                DEFAULT_NOTIFICATION_THROTTLE_MS,
                NotificationMessages.defaults(),
                TrayLabels.defaults());
    }

    /**
     * User-overridable text used for the tray balloon/toast that fires when
     * the service flips between Active and Paused. Defaults preserve the
     * previously hard-coded English copy.
     */
    public record NotificationMessages(
            String title,
            String pausedBody,
            String activeBody
    ) {
        public static final String DEFAULT_TITLE = "Intelligent Mouse Service";
        public static final String DEFAULT_PAUSED_BODY = "Paused — user activity detected.";
        public static final String DEFAULT_ACTIVE_BODY = "Resumed — no recent user activity.";

        public static NotificationMessages defaults() {
            return new NotificationMessages(
                    DEFAULT_TITLE, DEFAULT_PAUSED_BODY, DEFAULT_ACTIVE_BODY);
        }
    }

    /**
     * User-overridable text for every string visible in the system tray UI:
     * the tooltip prefix, all menu item labels, state descriptions in the
     * tooltip, and the autostart failure warning balloon.
     *
     * <p>Defaults match today's hard-coded English copy so existing users see
     * no change. Any key omitted from {@code config.yaml} falls back to its
     * default, so partial overrides are safe.
     */
    public record TrayLabels(
            String appName,
            String menuPause,
            String menuResume,
            String menuStopped,
            String menuOpenLog,
            String menuStartWithWindows,
            String menuQuit,
            String stateActive,
            String statePaused,
            String stateStopped,
            String autostartEnableFailure,
            String autostartDisableFailure
    ) {
        public static final String DEFAULT_APP_NAME           = "Intelligent Mouse Service";
        public static final String DEFAULT_MENU_PAUSE         = "Pause";
        public static final String DEFAULT_MENU_RESUME        = "Resume";
        public static final String DEFAULT_MENU_STOPPED       = "Stopped";
        public static final String DEFAULT_MENU_OPEN_LOG      = "Open log file";
        public static final String DEFAULT_MENU_START_WIN     = "Start with Windows";
        public static final String DEFAULT_MENU_QUIT          = "Quit";
        public static final String DEFAULT_STATE_ACTIVE       = "Active";
        public static final String DEFAULT_STATE_PAUSED       = "Paused";
        public static final String DEFAULT_STATE_STOPPED      = "Stopped";
        public static final String DEFAULT_AUTOSTART_ENABLE_FAIL  =
                "Could not enable Start with Windows. See log file for details.";
        public static final String DEFAULT_AUTOSTART_DISABLE_FAIL =
                "Could not disable Start with Windows. See log file for details.";

        public static TrayLabels defaults() {
            return new TrayLabels(
                    DEFAULT_APP_NAME,
                    DEFAULT_MENU_PAUSE,
                    DEFAULT_MENU_RESUME,
                    DEFAULT_MENU_STOPPED,
                    DEFAULT_MENU_OPEN_LOG,
                    DEFAULT_MENU_START_WIN,
                    DEFAULT_MENU_QUIT,
                    DEFAULT_STATE_ACTIVE,
                    DEFAULT_STATE_PAUSED,
                    DEFAULT_STATE_STOPPED,
                    DEFAULT_AUTOSTART_ENABLE_FAIL,
                    DEFAULT_AUTOSTART_DISABLE_FAIL
            );
        }
    }
}
