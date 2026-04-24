package com.replit.mouseservice.config;

/** High-level behavioural toggles. */
public record BehaviorConfig(
        boolean pauseOnUserInput,
        boolean autoStart,
        boolean notifyOnStateChange,
        boolean startWithWindows,
        NotificationMessages notifications
) {
    public static BehaviorConfig defaults() {
        return new BehaviorConfig(true, true, true, false, NotificationMessages.defaults());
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
}
