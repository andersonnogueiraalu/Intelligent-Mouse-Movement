package com.replit.mouseservice.strategy;

import com.replit.mouseservice.action.NullMouseController;
import com.replit.mouseservice.config.MovementConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class StrategySelectorTest {

    private static MovementConfig cfg(String strategy, List<MovementConfig.WeightedStrategy> mix) {
        return new MovementConfig(strategy, MovementConfig.IntervalConfig.defaults(), "subtle", mix,
                MovementConfig.HumanCurveConfig.defaults(),
                MovementConfig.RandomSmallConfig.defaults());
    }

    @Test
    void selectsConcreteStrategyByName() {
        MovementStrategy s = new StrategySelector(cfg("human-curve", List.of()))
                .select(new NullMouseController());
        assertEquals("human-curve", s.name());
    }

    @Test
    void unknownStrategyFallsBackToMicroJitter() {
        MovementStrategy s = new StrategySelector(cfg("does-not-exist", List.of()))
                .select(new NullMouseController());
        assertEquals("micro-jitter", s.name());
    }

    @Test
    void mixedWithoutMixListUsesEqualWeightsAcrossAllThree() {
        MovementStrategy s = new StrategySelector(cfg("mixed", List.of()))
                .select(new NullMouseController());
        assertInstanceOf(MixedStrategy.class, s);
        assertEquals("mixed", s.name());
    }

    @Test
    void mixedWithExplicitMixListUsesIt() {
        MovementStrategy s = new StrategySelector(cfg("mixed", List.of(
                new MovementConfig.WeightedStrategy("micro-jitter", 1.0),
                new MovementConfig.WeightedStrategy("human-curve", 2.0)
        ))).select(new NullMouseController());
        assertInstanceOf(MixedStrategy.class, s);
    }

    @Test
    void mixedDropsInvalidEntriesAndKeepsValidOnes() {
        MovementStrategy s = new StrategySelector(cfg("mixed", List.of(
                new MovementConfig.WeightedStrategy("nonsense", 1.0),
                new MovementConfig.WeightedStrategy("random-small", -1.0),
                new MovementConfig.WeightedStrategy("human-curve", 2.0)
        ))).select(new NullMouseController());
        assertInstanceOf(MixedStrategy.class, s);
    }

    @Test
    void mixedWithAllInvalidEntriesFallsBackToMicroJitter() {
        MovementStrategy s = new StrategySelector(cfg("mixed", List.of(
                new MovementConfig.WeightedStrategy("nope", 1.0),
                new MovementConfig.WeightedStrategy("mixed", 1.0)   // no recursion
        ))).select(new NullMouseController());
        assertEquals("micro-jitter", s.name());
    }
}
