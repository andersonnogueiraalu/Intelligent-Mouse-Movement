package com.replit.mouseservice.control;

/**
 * Lifecycle callbacks fired by {@link MovementScheduler} immediately around
 * a synthetic mouse movement. Components that observe global input (e.g.
 * {@link GlobalInputHook}) implement this so they can ignore events that
 * the service itself just generated — otherwise the next idle check would
 * always see "user activity" and the scheduler would never fire again.
 */
public interface SimulatedMovementListener {

    SimulatedMovementListener NO_OP = new SimulatedMovementListener() {
        @Override public void beginSimulatedMovement() {}
        @Override public void endSimulatedMovement() {}
    };

    void beginSimulatedMovement();

    void endSimulatedMovement();
}
