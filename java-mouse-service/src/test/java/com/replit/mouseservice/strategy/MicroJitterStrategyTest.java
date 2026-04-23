package com.replit.mouseservice.strategy;

import com.replit.mouseservice.action.NullMouseController;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MicroJitterStrategyTest {

    @Test
    void executeMovesPlusOneAndBack() {
        NullMouseController controller = new NullMouseController(new Point(500, 500));
        MicroJitterStrategy strategy = new MicroJitterStrategy(controller, 0L);

        strategy.execute();

        List<Point> moves = controller.recordedMoves();
        assertEquals(2, moves.size(), "Expected exactly two moves: nudge + return");
        assertEquals(new Point(501, 500), moves.get(0));
        assertEquals(new Point(500, 500), moves.get(1));
    }

    @Test
    void nameIsStable() {
        assertEquals("micro-jitter",
                new MicroJitterStrategy(new NullMouseController()).name());
    }
}
