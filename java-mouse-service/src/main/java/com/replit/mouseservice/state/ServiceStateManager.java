package com.replit.mouseservice.state;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe holder for the current {@link ServiceState}.
 *
 * <p>{@link ServiceState#STOPPED} is terminal: once entered, no further
 * transitions are allowed.
 */
public final class ServiceStateManager {

    private static final Logger log = LoggerFactory.getLogger(ServiceStateManager.class);

    private final AtomicReference<ServiceState> current;

    public ServiceStateManager() {
        this(ServiceState.PAUSED);
    }

    public ServiceStateManager(ServiceState initial) {
        this.current = new AtomicReference<>(initial);
    }

    public ServiceState current() {
        return current.get();
    }

    public boolean isActive() {
        return current.get() == ServiceState.ACTIVE;
    }

    public boolean isStopped() {
        return current.get() == ServiceState.STOPPED;
    }

    /**
     * Atomically move to {@code next}. STOPPED is terminal.
     *
     * @return {@code true} if the state was changed, {@code false} otherwise.
     */
    public boolean transitionTo(ServiceState next) {
        while (true) {
            ServiceState now = current.get();
            if (now == next) return false;
            if (now == ServiceState.STOPPED) {
                log.debug("Refusing transition {} -> {} (terminal state).", now, next);
                return false;
            }
            if (current.compareAndSet(now, next)) {
                log.info("State transition: {} -> {}", now, next);
                return true;
            }
        }
    }
}
