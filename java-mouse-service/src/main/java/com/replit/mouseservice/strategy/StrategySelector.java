package com.replit.mouseservice.strategy;

import com.replit.mouseservice.action.MouseController;
import com.replit.mouseservice.config.MovementConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Maps a {@link MovementConfig#strategy()} string onto a concrete
 * {@link MovementStrategy} instance. Centralising the mapping here keeps
 * {@link MouseMovementService} composition-free of conditional logic and
 * makes adding new strategies (Phase 3 / Phase 4) a one-line change.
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
            case RandomSmallMovementStrategy.NAME -> new RandomSmallMovementStrategy(controller);
            case HumanCurveStrategy.NAME -> new HumanCurveStrategy(controller);
            default -> {
                log.warn("Unknown movement strategy '{}'. Falling back to '{}'.",
                        config.strategy(), MicroJitterStrategy.NAME);
                yield new MicroJitterStrategy(controller);
            }
        };
        log.info("Selected movement strategy: {}", strategy.name());
        return strategy;
    }
}
