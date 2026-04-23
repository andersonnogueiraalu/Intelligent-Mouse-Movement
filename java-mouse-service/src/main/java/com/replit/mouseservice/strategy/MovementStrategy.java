package com.replit.mouseservice.strategy;

/**
 * Strategy interface for cursor-movement algorithms.
 *
 * <p>Implementations must be safe to call repeatedly from a scheduler
 * thread and must always leave the cursor at (or very close to) its
 * starting position so the user never notices the manipulation.
 */
public interface MovementStrategy {

    /** Short, stable identifier used for logging and config selection. */
    String name();

    /** Execute one movement cycle. */
    void execute();
}
