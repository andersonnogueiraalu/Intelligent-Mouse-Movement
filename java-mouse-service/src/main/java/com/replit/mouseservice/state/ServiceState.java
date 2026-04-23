package com.replit.mouseservice.state;

/** Lifecycle state of the background service. */
public enum ServiceState {
    /** Service is alive and actively scheduling movements. */
    ACTIVE,
    /** Service is alive but suppressing movements (e.g. user is at the keyboard). */
    PAUSED,
    /** Service has been shut down. Terminal state. */
    STOPPED
}
