package com.replit.mouseservice.control;

import com.github.kwhat.jnativehook.GlobalScreen;
import com.github.kwhat.jnativehook.NativeHookException;
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent;
import com.github.kwhat.jnativehook.keyboard.NativeKeyListener;
import com.github.kwhat.jnativehook.mouse.NativeMouseEvent;
import com.github.kwhat.jnativehook.mouse.NativeMouseInputListener;
import com.github.kwhat.jnativehook.mouse.NativeMouseWheelEvent;
import com.github.kwhat.jnativehook.mouse.NativeMouseWheelListener;
import com.replit.mouseservice.state.LastActivityTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

/**
 * Bridges JNativeHook's OS-level keyboard / mouse hook into
 * {@link LastActivityTracker}. Every real key press, mouse click, scroll,
 * or move (outside of the service's own simulated movements) updates the
 * tracker's last-activity timestamp.
 *
 * <p>Implements {@link SimulatedMovementListener} so the
 * {@link MovementScheduler} can mark the brief window during which our own
 * synthetic motion produces native events that must be ignored.
 *
 * <p>Failures to install the hook (unsupported platform, missing native
 * libraries, headless environment) are logged and swallowed: the rest of
 * the service still runs, it just falls back to the Phase-1 behaviour
 * where the tracker is only ever advanced by the service itself.
 */
public final class GlobalInputHook
        implements SimulatedMovementListener,
                   NativeKeyListener,
                   NativeMouseInputListener,
                   NativeMouseWheelListener {

    private static final Logger log = LoggerFactory.getLogger(GlobalInputHook.class);

    /**
     * Grace window applied after a simulated movement finishes. JNativeHook
     * delivers events asynchronously, so we keep ignoring move/drag events
     * for a short period to be sure the synthetic events have drained.
     */
    private static final long SIMULATION_GRACE_MS = 750L;

    private final LastActivityTracker tracker;
    private final AtomicInteger simulatingDepth = new AtomicInteger(0);
    private final AtomicLong simulationGraceUntilMs = new AtomicLong(0);

    private volatile boolean installed;

    public GlobalInputHook(LastActivityTracker tracker) {
        this.tracker = tracker;
    }

    /**
     * Register the global hook. Safe to call once; subsequent calls while
     * already installed are no-ops. Returns true on success, false when the
     * hook could not be registered (caller may continue without it).
     */
    public synchronized boolean start() {
        if (installed) {
            log.debug("Global input hook already installed.");
            return true;
        }
        // JNativeHook is chatty by default — quiet its java.util.logging logger.
        java.util.logging.Logger jnh =
                java.util.logging.Logger.getLogger(GlobalScreen.class.getPackage().getName());
        jnh.setLevel(Level.WARNING);
        jnh.setUseParentHandlers(false);

        try {
            GlobalScreen.registerNativeHook();
        } catch (NativeHookException e) {
            log.warn("Could not register global input hook ({}). " +
                    "Service will run without real-input detection — " +
                    "user activity will not pause movements.", e.getMessage());
            return false;
        } catch (Throwable t) {
            // UnsatisfiedLinkError, SecurityException, etc.
            log.warn("Global input hook unavailable on this platform. " +
                    "Service will run without real-input detection.", t);
            return false;
        }
        GlobalScreen.addNativeKeyListener(this);
        GlobalScreen.addNativeMouseListener(this);
        GlobalScreen.addNativeMouseMotionListener(this);
        GlobalScreen.addNativeMouseWheelListener(this);
        installed = true;
        log.info("Global input hook installed — real keyboard and mouse " +
                "activity will pause the service.");
        return true;
    }

    /** Unregister the global hook. Safe to call when not installed. */
    public synchronized void stop() {
        if (!installed) return;
        try {
            GlobalScreen.removeNativeKeyListener(this);
            GlobalScreen.removeNativeMouseListener(this);
            GlobalScreen.removeNativeMouseMotionListener(this);
            GlobalScreen.removeNativeMouseWheelListener(this);
            GlobalScreen.unregisterNativeHook();
        } catch (NativeHookException e) {
            log.warn("Failed to cleanly unregister global input hook.", e);
        } catch (Throwable t) {
            log.warn("Error while removing global input hook.", t);
        } finally {
            installed = false;
            log.info("Global input hook removed.");
        }
    }

    public boolean isInstalled() {
        return installed;
    }

    // --- SimulatedMovementListener --------------------------------------

    @Override
    public void beginSimulatedMovement() {
        simulatingDepth.incrementAndGet();
    }

    @Override
    public void endSimulatedMovement() {
        int depth = simulatingDepth.decrementAndGet();
        if (depth < 0) {
            // Defensive: never let the counter go negative.
            simulatingDepth.set(0);
            depth = 0;
        }
        if (depth == 0) {
            simulationGraceUntilMs.set(System.currentTimeMillis() + SIMULATION_GRACE_MS);
        }
    }

    private boolean isWithinSimulationWindow() {
        return simulatingDepth.get() > 0
                || System.currentTimeMillis() < simulationGraceUntilMs.get();
    }

    // --- Keyboard --------------------------------------------------------

    @Override public void nativeKeyPressed(NativeKeyEvent e) {
        // Real keystrokes are never produced by this service.
        tracker.recordActivity();
    }
    @Override public void nativeKeyReleased(NativeKeyEvent e) { /* no-op */ }
    @Override public void nativeKeyTyped(NativeKeyEvent e) { /* no-op */ }

    // --- Mouse buttons + scroll -----------------------------------------

    @Override public void nativeMouseClicked(NativeMouseEvent e) { /* no-op */ }

    @Override public void nativeMousePressed(NativeMouseEvent e) {
        // The service never issues clicks, so any press is a real user.
        tracker.recordActivity();
    }

    @Override public void nativeMouseReleased(NativeMouseEvent e) { /* no-op */ }

    @Override public void nativeMouseWheelMoved(NativeMouseWheelEvent e) {
        tracker.recordActivity();
    }

    // --- Mouse motion ----------------------------------------------------

    @Override public void nativeMouseMoved(NativeMouseEvent e) {
        if (isWithinSimulationWindow()) return;
        tracker.recordActivity();
    }

    @Override public void nativeMouseDragged(NativeMouseEvent e) {
        if (isWithinSimulationWindow()) return;
        tracker.recordActivity();
    }
}
