package com.replit.mouseservice.strategy;

import com.replit.mouseservice.action.NullMouseController;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MixedStrategyTest {

    @Test
    void nameIsMixed() {
        MixedStrategy mix = new MixedStrategy(List.of(
                new MixedStrategy.Entry(new MicroJitterStrategy(new NullMouseController()), 1.0)));
        assertEquals(MixedStrategy.NAME, mix.name());
    }

    @Test
    void weightedPickRespectsCumulativeBoundaries() {
        MovementStrategy a = new NamedStub("a");
        MovementStrategy b = new NamedStub("b");
        MovementStrategy c = new NamedStub("c");
        // weights 1, 3, 1 → totalWeight = 5; boundaries at 1 and 4 (out of 5).
        List<MixedStrategy.Entry> entries = List.of(
                new MixedStrategy.Entry(a, 1.0),
                new MixedStrategy.Entry(b, 3.0),
                new MixedStrategy.Entry(c, 1.0));

        // With totalWeight = 5, the supplier returns r/5; pick uses r*5.
        // Map raw double in [0,1) to which bucket it falls in.
        assertSame(a, new MixedStrategy(entries, () -> 0.0).pick());
        assertSame(a, new MixedStrategy(entries, () -> 0.19).pick());     // 0.19*5=0.95 < 1
        assertSame(b, new MixedStrategy(entries, () -> 0.20).pick());     // 0.20*5=1.0  >= 1
        assertSame(b, new MixedStrategy(entries, () -> 0.79).pick());     // 0.79*5=3.95 < 4
        assertSame(c, new MixedStrategy(entries, () -> 0.80).pick());     // 0.80*5=4.0  >= 4
        assertSame(c, new MixedStrategy(entries, () -> 0.999).pick());
    }

    @Test
    void executeDelegatesToPickedChild() {
        AtomicInteger countA = new AtomicInteger();
        AtomicInteger countB = new AtomicInteger();
        MovementStrategy a = new CountingStub("a", countA);
        MovementStrategy b = new CountingStub("b", countB);

        // Force pick of 'a': r=0.0 < boundary at 1.0 (totalWeight 2.0).
        new MixedStrategy(List.of(
                new MixedStrategy.Entry(a, 1.0),
                new MixedStrategy.Entry(b, 1.0)
        ), () -> 0.0).execute();

        assertEquals(1, countA.get());
        assertEquals(0, countB.get());
    }

    @Test
    void rejectsEmptyEntries() {
        assertThrows(IllegalArgumentException.class, () -> new MixedStrategy(List.of()));
    }

    @Test
    void rejectsNonPositiveWeight() {
        MovementStrategy a = new NamedStub("a");
        assertThrows(IllegalArgumentException.class,
                () -> new MixedStrategy(List.of(new MixedStrategy.Entry(a, 0.0))));
        assertThrows(IllegalArgumentException.class,
                () -> new MixedStrategy(List.of(new MixedStrategy.Entry(a, -1.0))));
    }

    // ---- lastPicked() tests ----

    @Test
    void lastPickedIsNullBeforeFirstExecute() {
        MixedStrategy mix = new MixedStrategy(List.of(
                new MixedStrategy.Entry(new NamedStub("a"), 1.0)));
        assertNull(mix.lastPicked(), "lastPicked() must be null before execute() is called");
    }

    @Test
    void lastPickedReturnsChosenChildAfterExecute() {
        MovementStrategy a = new NamedStub("a");
        MovementStrategy b = new NamedStub("b");
        MixedStrategy mix = new MixedStrategy(
                List.of(new MixedStrategy.Entry(a, 1.0),
                        new MixedStrategy.Entry(b, 1.0)),
                () -> 0.0); // always picks 'a'

        mix.execute();

        assertSame(a, mix.lastPicked(), "lastPicked() should return the strategy that just ran");
    }

    @Test
    void lastPickedUpdatesOnSubsequentExecutes() {
        MovementStrategy a = new NamedStub("a");
        MovementStrategy b = new NamedStub("b");

        // Flip between the two entries deterministically.
        int[] call = {0};
        double[] values = {0.0, 0.9}; // 0.0 → a, 0.9 → b (totalWeight=2, boundaries at 1)
        MixedStrategy mix = new MixedStrategy(
                List.of(new MixedStrategy.Entry(a, 1.0),
                        new MixedStrategy.Entry(b, 1.0)),
                () -> values[call[0]++ % 2]);

        mix.execute();
        assertSame(a, mix.lastPicked(), "first call should pick 'a'");

        mix.execute();
        assertSame(b, mix.lastPicked(), "second call should pick 'b'");
    }

    private static final class NamedStub implements MovementStrategy {
        private final String name;
        NamedStub(String name) { this.name = name; }
        @Override public String name() { return name; }
        @Override public void execute() { /* no-op */ }
    }

    private static final class CountingStub implements MovementStrategy {
        private final String name;
        private final AtomicInteger counter;
        CountingStub(String name, AtomicInteger counter) {
            this.name = name;
            this.counter = counter;
        }
        @Override public String name() { return name; }
        @Override public void execute() { counter.incrementAndGet(); }
    }
}
