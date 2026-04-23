package com.replit.mouseservice.state;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe holder for the current {@link ServiceState}.
 *
 * <p>{@link ServiceState#STOPPED} is terminal: once entered, no further
 * transitions are allowed.
 *
 * <p>Listeners can be registered via {@link #addListener(StateChangeListener)}
 * to be notified of every successful transition. Listener invocations happen
 * on whichever thread performed the transition; listener exceptions are
 * caught and logged so a misbehaving listener can never block a state change.
 */
public final class ServiceStateManager {

    private static final Logger log = LoggerFactory.getLogger(ServiceStateManager.class);

    private final AtomicReference<ServiceState> current;
    private final List<StateChangeListener> listeners = new CopyOnWriteArrayList<>();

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

    /** Register a listener invoked after every successful state transition. */
    public void addListener(StateChangeListener listener) {
        listeners.add(listener);
    }

    public void removeListener(StateChangeListener listener) {
        listeners.remove(listener);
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
                fireStateChanged(now, next);
                return true;
            }
        }
    }

    private void fireStateChanged(ServiceState previous, ServiceState next) {
        for (StateChangeListener listener : listeners) {
            try {
                listener.onStateChanged(previous, next);
            } catch (RuntimeException e) {
                log.warn("State change listener {} threw — ignoring.",
                        listener.getClass().getName(), e);
            }
        }
    }

    /** Callback invoked after a successful state transition. */
    @FunctionalInterface
    public interface StateChangeListener {
        void onStateChanged(ServiceState previous, ServiceState next);
    }
}
