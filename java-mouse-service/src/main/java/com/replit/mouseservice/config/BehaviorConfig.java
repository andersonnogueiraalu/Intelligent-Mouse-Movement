package com.replit.mouseservice.config;

/** High-level behavioural toggles. */
public record BehaviorConfig(
        boolean pauseOnUserInput,
        boolean autoStart,
        boolean notifyOnStateChange,
        boolean startWithWindows
) {
    public static BehaviorConfig defaults() {
        return new BehaviorConfig(true, true, true, false);
    }
}
