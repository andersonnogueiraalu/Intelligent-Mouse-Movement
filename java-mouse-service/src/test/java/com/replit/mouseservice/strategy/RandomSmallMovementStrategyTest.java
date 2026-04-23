package com.replit.mouseservice.strategy;

import com.replit.mouseservice.action.NullMouseController;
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
    void executeStaysWithinTenPixelRadius() {
        Point origin = new Point(0, 0);
        NullMouseController controller = new NullMouseController(origin);
        RandomSmallMovementStrategy strategy = new RandomSmallMovementStrategy(controller);

        strategy.execute();

        List<Point> moves = controller.recordedMoves();
        for (Point p : moves) {
            double distance = Math.hypot(p.x - origin.x, p.y - origin.y);
            assertTrue(distance <= 11.0,
                    "Move (" + p.x + ", " + p.y + ") exceeded 10px radius (" + distance + ")");
        }
    }

    @Test
    void nameIsStable() {
        assertEquals("random-small",
                new RandomSmallMovementStrategy(new NullMouseController()).name());
    }
}
