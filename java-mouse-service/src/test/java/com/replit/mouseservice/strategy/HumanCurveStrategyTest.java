package com.replit.mouseservice.strategy;

import com.replit.mouseservice.action.NullMouseController;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HumanCurveStrategyTest {

    @Test
    void executeAlwaysReturnsToOrigin() {
        Point origin = new Point(800, 600);
        NullMouseController controller = new NullMouseController(origin);
        HumanCurveStrategy strategy = new HumanCurveStrategy(controller);

        for (int i = 0; i < 25; i++) {
            strategy.execute();
            assertEquals(origin, controller.currentLocation(),
                    "Strategy must always return cursor to origin (iteration " + i + ")");
        }
    }

    @Test
    void executeStaysWithinReasonableRadius() {
        // Curvature can push intermediate samples beyond the straight-line
        // 25 px target radius. Allow generous slack: target radius (25)
        // plus the maximum perpendicular control-point offset
        // (25 * 0.45 ~= 12), rounded up.
        final double maxAllowedDistance = 45.0;

        Point origin = new Point(0, 0);
        NullMouseController controller = new NullMouseController(origin);
        HumanCurveStrategy strategy = new HumanCurveStrategy(controller);

        strategy.execute();

        List<Point> moves = controller.recordedMoves();
        assertTrue(moves.size() > 4, "Curve should sample many intermediate points");
        for (Point p : moves) {
            double distance = Math.hypot(p.x - origin.x, p.y - origin.y);
            assertTrue(distance <= maxAllowedDistance,
                    "Move (" + p.x + ", " + p.y + ") exceeded "
                            + maxAllowedDistance + "px (" + distance + ")");
        }
    }

    @Test
    void nameIsStable() {
        assertEquals("human-curve",
                new HumanCurveStrategy(new NullMouseController()).name());
    }
}
