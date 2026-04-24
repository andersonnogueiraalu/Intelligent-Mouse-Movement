package com.replit.mouseservice.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Loads {@link AppConfig} from YAML.
 *
 * <p>Resolution order:
 * <ol>
 *     <li>System property {@code mouseservice.config} (absolute or relative path).</li>
 *     <li>{@code config.yaml} in the current working directory.</li>
 *     <li>{@code config.yaml} on the classpath (bundled inside the JAR).</li>
 *     <li>Hard-coded {@link AppConfig#defaults()} as a final fallback.</li>
 * </ol>
 */
public final class ConfigLoader {

    private static final Logger log = LoggerFactory.getLogger(ConfigLoader.class);
    private static final String DEFAULT_FILE_NAME = "config.yaml";
    private static final String SYSTEM_PROPERTY = "mouseservice.config";

    private ConfigLoader() {
    }

    public static AppConfig load() {
        String override = System.getProperty(SYSTEM_PROPERTY);
        if (override != null && !override.isBlank()) {
            Path path = Path.of(override);
            log.info("Loading configuration from system property override: {}", path);
            return loadFromPath(path);
        }

        Path cwdPath = Path.of(DEFAULT_FILE_NAME);
        if (Files.isRegularFile(cwdPath)) {
            log.info("Loading configuration from working directory: {}", cwdPath.toAbsolutePath());
            return loadFromPath(cwdPath);
        }

        try (InputStream cp = ConfigLoader.class.getClassLoader()
                .getResourceAsStream(DEFAULT_FILE_NAME)) {
            if (cp != null) {
                log.info("Loading configuration from classpath: {}", DEFAULT_FILE_NAME);
                return parse(cp);
            }
        } catch (IOException e) {
            log.warn("Failed to read classpath config — falling back to defaults.", e);
        }

        log.warn("No configuration file found — using built-in defaults.");
        return AppConfig.defaults();
    }

    static AppConfig loadFromPath(Path path) {
        try (InputStream is = Files.newInputStream(path)) {
            return parse(is);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read configuration file: " + path, e);
        }
    }

    @SuppressWarnings("unchecked")
    static AppConfig parse(InputStream input) {
        Yaml yaml = new Yaml();
        Object loaded = yaml.load(input);
        if (loaded == null) {
            return AppConfig.defaults();
        }
        if (!(loaded instanceof Map)) {
            throw new IllegalStateException(
                    "Top-level YAML element must be a mapping, got: " + loaded.getClass());
        }
        Map<String, Object> root = (Map<String, Object>) loaded;
        return new AppConfig(
                parseMovement(asMap(root.get("movement"))),
                parseDetection(asMap(root.get("detection"))),
                parseLogging(asMap(root.get("logging"))),
                parseBehavior(asMap(root.get("behavior")))
        );
    }

    private static MovementConfig parseMovement(Map<String, Object> map) {
        MovementConfig defaults = MovementConfig.defaults();
        if (map == null) return defaults;

        Map<String, Object> intervalMap = asMap(map.get("interval"));
        MovementConfig.IntervalConfig interval = intervalMap == null
                ? defaults.interval()
                : parseInterval(intervalMap, defaults.interval());

        return new MovementConfig(
                asString(map.get("strategy"), defaults.strategy()),
                interval,
                asString(map.get("intensity"), defaults.intensity()),
                parseMix(map.get("mix")),
                parseHumanCurve(asMap(map.get("human_curve")), defaults.humanCurve(), "movement.human_curve"),
                parseRandomSmall(asMap(map.get("random_small")), defaults.randomSmall(), "movement.random_small")
        );
    }

    private static MovementConfig.IntervalConfig parseInterval(
            Map<String, Object> map,
            MovementConfig.IntervalConfig defaults) {
        long min = asLong(map.get("min"), defaults.min());
        long max = asLong(map.get("max"), defaults.max());

        if (min < 0) {
            log.warn("movement.interval.min ({}) must be >= 0 ms; clamping to 0.", min);
            min = 0L;
        }
        if (max < 0) {
            log.warn("movement.interval.max ({}) must be >= 0 ms; clamping to 0.", max);
            max = 0L;
        }
        if (min > max) {
            throw new ConfigValidationException(
                    "movement.interval.min (" + min + ") must be <= interval.max (" + max + ")");
        }
        return new MovementConfig.IntervalConfig(min, max);
    }

    /**
     * Parses {@code movement.human_curve}.
     *
     * <p>Resolution order for every field:
     * <ol>
     *   <li>Explicit sub-key in YAML (highest priority).</li>
     *   <li>Values from the named {@code preset}, if one is given.</li>
     *   <li>{@code defaults} passed in (hard-coded defaults, lowest priority).</li>
     * </ol>
     */
    private static MovementConfig.HumanCurveConfig parseHumanCurve(
            Map<String, Object> map,
            MovementConfig.HumanCurveConfig defaults,
            String context) {
        if (map == null) return defaults;

        // Resolve preset — its values become the per-field fallback so that
        // any explicit sub-key still wins.
        MovementConfig.HumanCurveConfig base = defaults;
        String presetName = asString(map.get("preset"), null);
        if (presetName != null) {
            MovementConfig.HumanCurvePreset preset =
                    MovementConfig.HumanCurvePreset.fromName(presetName);
            if (preset != null) {
                base = preset.config();
                log.debug("human_curve preset '{}' applied as base configuration.", presetName);
            } else {
                log.warn("[{}] Unknown human_curve preset '{}' — falling back to defaults. Valid values: {}.",
                        context,
                        presetName,
                        java.util.Arrays.stream(MovementConfig.HumanCurvePreset.values())
                                .map(p -> p.name().toLowerCase(java.util.Locale.ROOT))
                                .collect(java.util.stream.Collectors.joining(", ")));
            }
        }

        Map<String, Object> radius = asMap(map.get("radius"));
        int radiusMin = radius == null ? base.radiusMinPx()
                : (int) asLong(radius.get("min"), base.radiusMinPx());
        int radiusMax = radius == null ? base.radiusMaxPx()
                : (int) asLong(radius.get("max"), base.radiusMaxPx());

        Map<String, Object> stepPause = asMap(map.get("step_pause_ms"));
        long stepMin = stepPause == null ? base.stepPauseMinMs()
                : asLong(stepPause.get("min"), base.stepPauseMinMs());
        long stepMax = stepPause == null ? base.stepPauseMaxMs()
                : asLong(stepPause.get("max"), base.stepPauseMaxMs());

        Map<String, Object> dwell = asMap(map.get("dwell_ms"));
        long dwellMin = dwell == null ? base.dwellMinMs()
                : asLong(dwell.get("min"), base.dwellMinMs());
        long dwellMax = dwell == null ? base.dwellMaxMs()
                : asLong(dwell.get("max"), base.dwellMaxMs());

        double curvature = asDouble(map.get("curvature"), base.curvature());

        // --- validation ---
        if (radiusMin < 0) {
            log.warn("movement.human_curve.radius.min ({}) must be >= 0; clamping to 0.", radiusMin);
            radiusMin = 0;
        }
        if (radiusMax < 0) {
            log.warn("movement.human_curve.radius.max ({}) must be >= 0; clamping to 0.", radiusMax);
            radiusMax = 0;
        }
        if (radiusMin > radiusMax) {
            throw new ConfigValidationException(
                    "movement.human_curve.radius.min (" + radiusMin
                            + ") must be <= radius.max (" + radiusMax + ")");
        }
        if (stepMin < 0) {
            log.warn("movement.human_curve.step_pause_ms.min ({}) must be >= 0 ms; clamping to 0.", stepMin);
            stepMin = 0L;
        }
        if (stepMax < 0) {
            log.warn("movement.human_curve.step_pause_ms.max ({}) must be >= 0 ms; clamping to 0.", stepMax);
            stepMax = 0L;
        }
        if (stepMin > stepMax) {
            throw new ConfigValidationException(
                    "movement.human_curve.step_pause_ms.min (" + stepMin
                            + ") must be <= step_pause_ms.max (" + stepMax + ")");
        }
        if (dwellMin < 0) {
            log.warn("movement.human_curve.dwell_ms.min ({}) must be >= 0 ms; clamping to 0.", dwellMin);
            dwellMin = 0L;
        }
        if (dwellMax < 0) {
            log.warn("movement.human_curve.dwell_ms.max ({}) must be >= 0 ms; clamping to 0.", dwellMax);
            dwellMax = 0L;
        }
        if (dwellMin > dwellMax) {
            throw new ConfigValidationException(
                    "movement.human_curve.dwell_ms.min (" + dwellMin
                            + ") must be <= dwell_ms.max (" + dwellMax + ")");
        }

        return new MovementConfig.HumanCurveConfig(
                radiusMin, radiusMax, stepMin, stepMax, dwellMin, dwellMax, curvature);
    }

    /**
     * Parses {@code movement.random_small}.
     *
     * <p>Resolution order for every field:
     * <ol>
     *   <li>Explicit sub-key in YAML (highest priority).</li>
     *   <li>Values from the named {@code preset}, if one is given.</li>
     *   <li>{@code defaults} passed in (hard-coded defaults, lowest priority).</li>
     * </ol>
     */
    private static MovementConfig.RandomSmallConfig parseRandomSmall(
            Map<String, Object> map,
            MovementConfig.RandomSmallConfig defaults,
            String context) {
        if (map == null) return defaults;

        // Resolve preset — its values become the per-field fallback so that
        // any explicit sub-key still wins.
        MovementConfig.RandomSmallConfig base = defaults;
        String presetName = asString(map.get("preset"), null);
        if (presetName != null) {
            MovementConfig.RandomSmallPreset preset =
                    MovementConfig.RandomSmallPreset.fromName(presetName);
            if (preset != null) {
                base = preset.config();
                log.info("random_small preset '{}' active.",
                        preset.name().toLowerCase(java.util.Locale.ROOT));
            } else {
                log.warn("[{}] Unknown random_small preset '{}' — falling back to defaults. Valid values: {}.",
                        context,
                        presetName,
                        java.util.Arrays.stream(MovementConfig.RandomSmallPreset.values())
                                .map(p -> p.name().toLowerCase(java.util.Locale.ROOT))
                                .collect(java.util.stream.Collectors.joining(", ")));
            }
        }

        Map<String, Object> radius = asMap(map.get("radius"));
        int radiusMin = radius == null ? base.radiusMinPx()
                : (int) asLong(radius.get("min"), base.radiusMinPx());
        int radiusMax = radius == null ? base.radiusMaxPx()
                : (int) asLong(radius.get("max"), base.radiusMaxPx());

        int hopCount = (int) asLong(map.get("hop_count"), base.hopCount());

        Map<String, Object> hopPause = asMap(map.get("hop_pause_ms"));
        long hopPauseMin = hopPause == null ? base.hopPauseMinMs()
                : asLong(hopPause.get("min"), base.hopPauseMinMs());
        long hopPauseMax = hopPause == null ? base.hopPauseMaxMs()
                : asLong(hopPause.get("max"), base.hopPauseMaxMs());

        long holdMs = asLong(map.get("hold_ms"), base.holdMs());

        // --- validation ---
        if (radiusMin < 0) {
            log.warn("movement.random_small.radius.min ({}) must be >= 0; clamping to 0.", radiusMin);
            radiusMin = 0;
        }
        if (radiusMax < 0) {
            log.warn("movement.random_small.radius.max ({}) must be >= 0; clamping to 0.", radiusMax);
            radiusMax = 0;
        }
        if (radiusMin > radiusMax) {
            throw new ConfigValidationException(
                    "movement.random_small.radius.min (" + radiusMin
                            + ") must be <= radius.max (" + radiusMax + ")");
        }
        if (hopCount < 1) {
            log.warn("movement.random_small.hop_count ({}) must be >= 1; clamping to 1.", hopCount);
            hopCount = 1;
        }
        if (hopPauseMin < 0) {
            log.warn("movement.random_small.hop_pause_ms.min ({}) must be >= 0 ms; clamping to 0.", hopPauseMin);
            hopPauseMin = 0L;
        }
        if (hopPauseMax < 0) {
            log.warn("movement.random_small.hop_pause_ms.max ({}) must be >= 0 ms; clamping to 0.", hopPauseMax);
            hopPauseMax = 0L;
        }
        if (hopPauseMin > hopPauseMax) {
            throw new ConfigValidationException(
                    "movement.random_small.hop_pause_ms.min (" + hopPauseMin
                            + ") must be <= hop_pause_ms.max (" + hopPauseMax + ")");
        }
        if (holdMs < 0) {
            log.warn("movement.random_small.hold_ms ({}) must be >= 0 ms; clamping to 0.", holdMs);
            holdMs = 0L;
        }

        return new MovementConfig.RandomSmallConfig(
                radiusMin, radiusMax, hopCount, hopPauseMin, hopPauseMax, holdMs);
    }

    @SuppressWarnings("unchecked")
    private static List<MovementConfig.WeightedStrategy> parseMix(Object value) {
        if (!(value instanceof List<?> raw)) return List.of();
        List<MovementConfig.WeightedStrategy> out = new ArrayList<>(raw.size());
        for (int i = 0; i < raw.size(); i++) {
            Object item = raw.get(i);
            if (!(item instanceof Map<?, ?> m)) {
                log.warn("Ignoring malformed 'mix' entry (expected mapping): {}", item);
                continue;
            }
            Map<String, Object> entry = (Map<String, Object>) m;
            // Check only the preset name in any nested child strategy blocks so
            // that misspelled presets surface a WARN that identifies this mix
            // entry. Full structural validation is intentionally skipped here
            // to avoid throwing ConfigValidationException for numeric-range
            // issues inside mix entries. This runs before both the name check
            // and the weight check so that bad presets are never silently
            // swallowed regardless of why the entry is later skipped.
            String entryContext = "mix[" + i + "]";
            warnIfUnknownRandomSmallPreset(asMap(entry.get("random_small")),
                    entryContext + ".random_small");
            warnIfUnknownHumanCurvePreset(asMap(entry.get("human_curve")),
                    entryContext + ".human_curve");
            String name = asString(entry.get("name"), null);
            if (name == null || name.isBlank()) {
                log.warn("Ignoring 'mix' entry with missing 'name': {}", entry);
                continue;
            }
            double weight = asDouble(entry.get("weight"), 1.0);
            if (weight <= 0) {
                log.warn("Ignoring 'mix' entry '{}' with non-positive weight ({}); "
                        + "weight must be > 0.", name.trim(), weight);
                continue;
            }
            out.add(new MovementConfig.WeightedStrategy(name.trim(), weight));
        }
        return out;
    }

    /** Emits a WARN when the {@code preset} key inside a {@code random_small} map is unrecognised. */
    private static void warnIfUnknownRandomSmallPreset(Map<String, Object> map, String context) {
        if (map == null) return;
        String presetName = asString(map.get("preset"), null);
        if (presetName == null) return;
        if (MovementConfig.RandomSmallPreset.fromName(presetName) == null) {
            log.warn("[{}] Unknown random_small preset '{}' — falling back to defaults. Valid values: {}.",
                    context,
                    presetName,
                    java.util.Arrays.stream(MovementConfig.RandomSmallPreset.values())
                            .map(p -> p.name().toLowerCase(java.util.Locale.ROOT))
                            .collect(java.util.stream.Collectors.joining(", ")));
        }
    }

    /** Emits a WARN when the {@code preset} key inside a {@code human_curve} map is unrecognised. */
    private static void warnIfUnknownHumanCurvePreset(Map<String, Object> map, String context) {
        if (map == null) return;
        String presetName = asString(map.get("preset"), null);
        if (presetName == null) return;
        if (MovementConfig.HumanCurvePreset.fromName(presetName) == null) {
            log.warn("[{}] Unknown human_curve preset '{}' — falling back to defaults. Valid values: {}.",
                    context,
                    presetName,
                    java.util.Arrays.stream(MovementConfig.HumanCurvePreset.values())
                            .map(p -> p.name().toLowerCase(java.util.Locale.ROOT))
                            .collect(java.util.stream.Collectors.joining(", ")));
        }
    }

    private static DetectionConfig parseDetection(Map<String, Object> map) {
        DetectionConfig defaults = DetectionConfig.defaults();
        if (map == null) return defaults;

        long inactivityThreshold = asLong(
                map.get("inactivity_threshold"), defaults.inactivityThreshold());
        if (inactivityThreshold <= 0) {
            log.warn("detection.inactivity_threshold ({}) must be > 0 ms; "
                            + "ignoring and using default ({} ms).",
                    inactivityThreshold, defaults.inactivityThreshold());
            inactivityThreshold = defaults.inactivityThreshold();
        }

        long checkInterval = asLong(map.get("check_interval"), defaults.checkInterval());
        if (checkInterval <= 0) {
            log.warn("detection.check_interval ({}) must be > 0 ms; "
                            + "ignoring and using default ({} ms).",
                    checkInterval, defaults.checkInterval());
            checkInterval = defaults.checkInterval();
        }

        long graceMs = asLong(
                map.get("simulated_movement_grace_ms"), defaults.simulatedMovementGraceMs());
        if (graceMs < 0) {
            log.warn("detection.simulated_movement_grace_ms ({}) must be >= 0 ms; "
                            + "clamping to 0.",
                    graceMs);
            graceMs = 0L;
        }

        return new DetectionConfig(inactivityThreshold, checkInterval, graceMs);
    }

    private static LoggingConfig parseLogging(Map<String, Object> map) {
        LoggingConfig defaults = LoggingConfig.defaults();
        if (map == null) return defaults;
        return new LoggingConfig(
                asString(map.get("level"), defaults.level()),
                asString(map.get("file"), defaults.file()),
                asString(map.get("max_size"), defaults.maxSize())
        );
    }

    private static BehaviorConfig parseBehavior(Map<String, Object> map) {
        BehaviorConfig defaults = BehaviorConfig.defaults();
        if (map == null) return defaults;
        return new BehaviorConfig(
                asBool(map.get("pause_on_user_input"), defaults.pauseOnUserInput()),
                asBool(map.get("auto_start"), defaults.autoStart()),
                asBool(map.get("notify_on_state_change"), defaults.notifyOnStateChange()),
                asBool(map.get("start_with_windows"), defaults.startWithWindows()),
                Math.max(0L, asLong(map.get("notification_throttle_ms"),
                        defaults.notificationThrottleMs())),
                parseNotifications(asMap(map.get("notifications")), defaults.notifications()),
                parseTrayLabels(asMap(map.get("tray_labels")), defaults.trayLabels())
        );
    }

    private static BehaviorConfig.NotificationMessages parseNotifications(
            Map<String, Object> map,
            BehaviorConfig.NotificationMessages defaults) {
        if (map == null) return defaults;
        return new BehaviorConfig.NotificationMessages(
                asString(map.get("title"), defaults.title()),
                asString(map.get("paused_body"), defaults.pausedBody()),
                asString(map.get("active_body"), defaults.activeBody())
        );
    }

    private static BehaviorConfig.TrayLabels parseTrayLabels(
            Map<String, Object> map,
            BehaviorConfig.TrayLabels defaults) {
        if (map == null) return defaults;
        return new BehaviorConfig.TrayLabels(
                asString(map.get("app_name"),                defaults.appName()),
                asString(map.get("menu_pause"),              defaults.menuPause()),
                asString(map.get("menu_resume"),             defaults.menuResume()),
                asString(map.get("menu_stopped"),            defaults.menuStopped()),
                asString(map.get("menu_open_log"),           defaults.menuOpenLog()),
                asString(map.get("menu_start_with_windows"), defaults.menuStartWithWindows()),
                asString(map.get("menu_quit"),               defaults.menuQuit()),
                asString(map.get("state_active"),            defaults.stateActive()),
                asString(map.get("state_paused"),            defaults.statePaused()),
                asString(map.get("state_stopped"),           defaults.stateStopped()),
                asString(map.get("autostart_enable_failure"),  defaults.autostartEnableFailure()),
                asString(map.get("autostart_disable_failure"), defaults.autostartDisableFailure())
        );
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : null;
    }

    private static String asString(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    private static long asLong(Object value, long fallback) {
        if (value instanceof Number n) return n.longValue();
        if (value instanceof String s && !s.isBlank()) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return fallback;
    }

    private static double asDouble(Object value, double fallback) {
        if (value instanceof Number n) return n.doubleValue();
        if (value instanceof String s && !s.isBlank()) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return fallback;
    }

    private static boolean asBool(Object value, boolean fallback) {
        if (value instanceof Boolean b) return b;
        if (value instanceof String s) return Boolean.parseBoolean(s);
        return fallback;
    }
}
