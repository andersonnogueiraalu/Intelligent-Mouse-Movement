package com.replit.mouseservice.strategy;

import com.replit.mouseservice.action.NullMouseController;
import com.replit.mouseservice.config.MovementConfig.RandomSmallConfig;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RandomSmallMovementStrategyTest {

    @Test
    void executeAlwaysReturnsToOrigin() {
        Point origin = new Point(800, 600);
        NullMouseController controller = new NullMouseController(origin);
        RandomSmallMovementStrategy strategy = new RandomSmallMovementStrategy(controller);

        for (int i = 0; i < 25; i++) {
            strategy.execute();
            assertEquals(origin, controller.currentLocation(),
                    "Strategy must always return cursor to origin (iteration " + i + ")");
        }
    }

    @Test
    void executeStaysWithinConfiguredRadius() {
        Point origin = new Point(0, 0);
        RandomSmallConfig cfg = RandomSmallConfig.defaults(); // radiusMax = 10
        NullMouseController controller = new NullMouseController(origin);
        RandomSmallMovementStrategy strategy =
                new RandomSmallMovementStrategy(controller, cfg);

        strategy.execute();

        double allowedRadius = cfg.radiusMaxPx() + 1.0; // +1 for rounding margin
        List<Point> moves = controller.recordedMoves();
        for (Point p : moves) {
            double distance = Math.hypot(p.x - origin.x, p.y - origin.y);
            assertTrue(distance <= allowedRadius,
                    "Move (" + p.x + ", " + p.y + ") exceeded configured radius "
                            + cfg.radiusMaxPx() + " px (distance=" + distance + ")");
        }
    }

    @Test
    void customRadiusIsRespected() {
        Point origin = new Point(0, 0);
        // radiusMin = radiusMax = 20 → always exactly 20 px hop
        RandomSmallConfig cfg = new RandomSmallConfig(20, 20, 3, 0L, 0L, 0L);
        NullMouseController controller = new NullMouseController(origin);
        new RandomSmallMovementStrategy(controller, cfg).execute();

        // The apex position (last step of the outbound leg) must be ~20 px from origin.
        List<Point> moves = controller.recordedMoves();
        // Third recorded move is the apex (3 outbound hops, step==3/3==100%).
        Point apex = moves.get(2);
        double dist = Math.hypot(apex.x, apex.y);
        // Due to rounding, allow ±1 px.
        assertTrue(dist >= 19.0 && dist <= 21.0,
                "Apex distance should be ~20 px, got " + dist);
    }

    @Test
    void customHopCountProducesCorrectNumberOfMoves() {
        Point origin = new Point(0, 0);
        int hops = 5;
        // 5 outbound hops + hold + 5 inbound hops (step 4→0) + 1 snap-back = 11 moves
        RandomSmallConfig cfg = new RandomSmallConfig(10, 10, hops, 0L, 0L, 0L);
        NullMouseController controller = new NullMouseController(origin);
        new RandomSmallMovementStrategy(controller, cfg).execute();

        // outbound: hops moves; inbound: hops moves (steps hops-1 down to 0);
        // snap-back: 1 move → total = 2*hops + 1
        int expectedMoves = 2 * hops + 1;
        assertEquals(expectedMoves, controller.recordedMoves().size(),
                "Expected " + expectedMoves + " moveTo calls for hop_count=" + hops);
    }

    @Test
    void nullConfigFallsBackToDefaults() {
        NullMouseController controller = new NullMouseController(new Point(0, 0));
        // Should not throw; falls back to defaults internally.
        new RandomSmallMovementStrategy(controller, null).execute();
    }

    @Test
    void invertedRadiusBoundsAreNormalisedWithoutThrowing() {
        // radiusMin > radiusMax — constructor must swap them, not throw.
        RandomSmallConfig bad = new RandomSmallConfig(20, 5, 3, 0L, 0L, 0L);
        NullMouseController controller = new NullMouseController(new Point(0, 0));
        // Must not throw (ThreadLocalRandom.nextInt throws on inverted bounds).
        new RandomSmallMovementStrategy(controller, bad).execute();
    }

    @Test
    void zeroHopCountNormalisedToOne() {
        RandomSmallConfig bad = new RandomSmallConfig(5, 10, 0, 0L, 0L, 0L);
        NullMouseController controller = new NullMouseController(new Point(0, 0));
        // hop_count=0 would cause loops that never execute; normalise to 1.
        new RandomSmallMovementStrategy(controller, bad).execute();
        // With hop_count normalised to 1: 1 outbound + 1 inbound (step=0) + 1 snap = 3 moves
        assertEquals(3, controller.recordedMoves().size());
    }

    @Test
    void nameIsStable() {
        assertEquals("random-small",
                new RandomSmallMovementStrategy(new NullMouseController()).name());
    }
}
