package com.replit.mouseservice.strategy;

import com.replit.mouseservice.action.MouseController;
import com.replit.mouseservice.config.MovementConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Maps a {@link MovementConfig#strategy()} string onto a concrete
 * {@link MovementStrategy} instance. Centralising the mapping here keeps
 * {@link com.replit.mouseservice.MouseMovementService} composition-free of
 * conditional logic and makes adding new strategies a one-line change.
 *
 * <p>When the configured strategy is {@link MixedStrategy#NAME "mixed"} the
 * selector returns a {@link MixedStrategy} that picks one of the configured
 * children per cycle, weighted by {@link MovementConfig#mix()}. If no
 * {@code mix} list is provided the selector falls back to an equal-weight
 * rotation across all built-in strategies.
 */
public final class StrategySelector {

    private static final Logger log = LoggerFactory.getLogger(StrategySelector.class);

    private final MovementConfig config;

    public StrategySelector(MovementConfig config) {
        this.config = config;
    }

    public MovementStrategy select(MouseController controller) {
        String name = config.strategy() == null ? "" : config.strategy().trim().toLowerCase();
        MovementStrategy strategy = switch (name) {
            case MicroJitterStrategy.NAME -> new MicroJitterStrategy(controller);
            case RandomSmallMovementStrategy.NAME ->
                    new RandomSmallMovementStrategy(controller, config.randomSmall());
            case HumanCurveStrategy.NAME -> new HumanCurveStrategy(controller, config.humanCurve());
            case MixedStrategy.NAME -> buildMixed(controller);
            default -> {
                log.warn("Unknown movement strategy '{}'. Falling back to '{}'.",
                        config.strategy(), MicroJitterStrategy.NAME);
                yield new MicroJitterStrategy(controller);
            }
        };
        log.info("Selected movement strategy: {}", strategy.name());
        return strategy;
    }

    private MovementStrategy buildMixed(MouseController controller) {
        List<MovementConfig.WeightedStrategy> mix = config.mix();
        List<MixedStrategy.Entry> entries = new ArrayList<>();

        if (mix == null || mix.isEmpty()) {
            log.info("strategy='mixed' with no 'mix' list — defaulting to equal weights "
                    + "across micro-jitter, random-small, and human-curve.");
            entries.add(new MixedStrategy.Entry(new MicroJitterStrategy(controller), 1.0));
            entries.add(new MixedStrategy.Entry(
                    new RandomSmallMovementStrategy(controller, config.randomSmall()), 1.0));
            entries.add(new MixedStrategy.Entry(new HumanCurveStrategy(controller, config.humanCurve()), 1.0));
        } else {
            for (MovementConfig.WeightedStrategy w : mix) {
                if (w == null || w.name() == null || w.name().isBlank()) {
                    log.warn("Skipping mix entry with missing name: {}", w);
                    continue;
                }
                if (!(w.weight() > 0.0)) {
                    log.warn("Skipping mix entry '{}' with non-positive weight: {}",
                            w.name(), w.weight());
                    continue;
                }
                MovementStrategy child = buildLeaf(w.name(), controller);
                if (child == null) {
                    log.warn("Skipping unknown mix entry '{}'.", w.name());
                    continue;
                }
                entries.add(new MixedStrategy.Entry(child, w.weight()));
            }
            if (entries.isEmpty()) {
                log.warn("'mix' list contained no usable entries — falling back to '{}'.",
                        MicroJitterStrategy.NAME);
                return new MicroJitterStrategy(controller);
            }
        }
        return new MixedStrategy(entries);
    }

    private MovementStrategy buildLeaf(String name, MouseController controller) {
        return switch (name.trim().toLowerCase()) {
            case MicroJitterStrategy.NAME -> new MicroJitterStrategy(controller);
            case RandomSmallMovementStrategy.NAME ->
                    new RandomSmallMovementStrategy(controller, config.randomSmall());
            case HumanCurveStrategy.NAME -> new HumanCurveStrategy(controller, config.humanCurve());
            // 'mixed' inside 'mix' would be nonsensical recursion — reject it.
            default -> null;
        };
    }
}
