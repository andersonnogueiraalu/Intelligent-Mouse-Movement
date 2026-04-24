package com.replit.mouseservice.strategy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;

/**
 * Composite movement strategy that picks one of its child strategies per
 * {@link #execute()} call according to per-child weights. Rotating the
 * underlying movement shape across cycles makes the synthetic input harder
 * to fingerprint than running a single algorithm on a loop.
 *
 * <p>Weights are positive doubles; they are normalized internally so any
 * positive scale works (e.g. {@code 1,2,1} ≡ {@code 0.25,0.5,0.25}).
 */
public final class MixedStrategy implements MovementStrategy {

    public static final String NAME = "mixed";

    private static final Logger log = LoggerFactory.getLogger(MixedStrategy.class);

    private final List<Entry> entries;
    private final double totalWeight;
    private final DoubleSupplier randomSource;

    /**
     * The child strategy that was selected on the most recent {@link #execute()}
     * call, or {@code null} if {@code execute()} has never been called.
     * Written by the scheduler thread before the child runs; safe to read from
     * the same thread immediately after {@code execute()} returns.
     */
    private volatile MovementStrategy lastPicked;

    public MixedStrategy(List<Entry> entries) {
        this(entries, () -> ThreadLocalRandom.current().nextDouble());
    }

    /**
     * Test-friendly constructor: callers can inject a deterministic source
     * of doubles in [0.0, 1.0) for assertions about which child gets picked.
     */
    public MixedStrategy(List<Entry> entries, DoubleSupplier randomSource) {
        Objects.requireNonNull(entries, "entries");
        if (entries.isEmpty()) {
            throw new IllegalArgumentException("MixedStrategy requires at least one entry.");
        }
        double total = 0.0;
        for (Entry e : entries) {
            if (e == null || e.strategy() == null) {
                throw new IllegalArgumentException("MixedStrategy entries cannot be null.");
            }
            if (!(e.weight() > 0.0) || Double.isNaN(e.weight()) || Double.isInfinite(e.weight())) {
                throw new IllegalArgumentException(
                        "MixedStrategy entry '" + e.strategy().name()
                                + "' has invalid weight: " + e.weight());
            }
            total += e.weight();
        }
        this.entries = List.copyOf(entries);
        this.totalWeight = total;
        this.randomSource = Objects.requireNonNull(randomSource, "randomSource");
    }

    @Override
    public String name() {
        return NAME;
    }

    /**
     * Returns the child strategy that was selected on the most recent
     * {@link #execute()} call, or {@code null} if {@code execute()} has not
     * yet been called.
     */
    public MovementStrategy lastPicked() {
        return lastPicked;
    }

    @Override
    public void execute() {
        MovementStrategy chosen = pick();
        lastPicked = chosen;
        log.debug("MixedStrategy picked '{}' for this cycle.", chosen.name());
        chosen.execute();
    }

    MovementStrategy pick() {
        double r = randomSource.getAsDouble() * totalWeight;
        double cumulative = 0.0;
        for (Entry e : entries) {
            cumulative += e.weight();
            if (r < cumulative) {
                return e.strategy();
            }
        }
        // Floating-point edge case (r == totalWeight): return the last entry.
        return entries.get(entries.size() - 1).strategy();
    }

    /** A single weighted child strategy in the rotation. */
    public record Entry(MovementStrategy strategy, double weight) {
    }
}
