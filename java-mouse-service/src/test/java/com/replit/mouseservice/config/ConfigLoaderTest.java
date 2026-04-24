package com.replit.mouseservice.config;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigLoaderTest {

    @Test
    void parsesFullDocument() {
        String yaml = """
                movement:
                  strategy: "random-small"
                  interval:
                    min: 1000
                    max: 2000
                  intensity: "moderate"
                detection:
                  inactivity_threshold: 5000
                  check_interval: 250
                  simulated_movement_grace_ms: 1500
                logging:
                  level: "DEBUG"
                  file: "test.log"
                  max_size: "5MB"
                behavior:
                  pause_on_user_input: false
                  auto_start: false
                  notify_on_state_change: false
                """;

        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals("random-small", config.movement().strategy());
        assertEquals(1000L, config.movement().interval().min());
        assertEquals(2000L, config.movement().interval().max());
        assertEquals("moderate", config.movement().intensity());

        assertEquals(5000L, config.detection().inactivityThreshold());
        assertEquals(250L, config.detection().checkInterval());
        assertEquals(1500L, config.detection().simulatedMovementGraceMs());

        assertEquals("DEBUG", config.logging().level());
        assertEquals("test.log", config.logging().file());

        assertFalse(config.behavior().pauseOnUserInput());
        assertFalse(config.behavior().autoStart());
        assertFalse(config.behavior().notifyOnStateChange());
    }

    @Test
    void parsesMixedStrategyWithWeightedList() {
        String yaml = """
                movement:
                  strategy: "mixed"
                  mix:
                    - { name: "micro-jitter", weight: 2 }
                    - { name: "random-small", weight: 1 }
                    - { name: "human-curve",  weight: 3 }
                """;

        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals("mixed", config.movement().strategy());
        assertEquals(3, config.movement().mix().size());
        assertEquals("micro-jitter", config.movement().mix().get(0).name());
        assertEquals(2.0, config.movement().mix().get(0).weight());
        assertEquals("human-curve", config.movement().mix().get(2).name());
        assertEquals(3.0, config.movement().mix().get(2).weight());
    }

    @Test
    void mixedWithoutMixListYieldsEmptyMix() {
        String yaml = "movement:\n  strategy: \"mixed\"\n";
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals("mixed", config.movement().strategy());
        assertTrue(config.movement().mix().isEmpty());
    }

    @Test
    void mixEntriesMissingNameAreIgnored() {
        String yaml = """
                movement:
                  strategy: "mixed"
                  mix:
                    - { weight: 5 }
                    - { name: "human-curve", weight: 1 }
                """;
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals(1, config.movement().mix().size());
        assertEquals("human-curve", config.movement().mix().get(0).name());
    }

    @Test
    void parsesNotificationThrottleMs() {
        String yaml = "behavior:\n  notification_throttle_ms: 5000\n";
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals(5_000L, config.behavior().notificationThrottleMs());
    }

    @Test
    void notificationThrottleMsDefaultsWhenAbsent() {
        String yaml = "behavior:\n  notify_on_state_change: true\n";
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals(BehaviorConfig.DEFAULT_NOTIFICATION_THROTTLE_MS,
                config.behavior().notificationThrottleMs());
    }

    @Test
    void negativeNotificationThrottleClampedToZero() {
        String yaml = "behavior:\n  notification_throttle_ms: -10\n";
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals(0L, config.behavior().notificationThrottleMs());
    }

    @Test
    void parsesNotificationMessages() {
        String yaml = """
                behavior:
                  notifications:
                    title: "Mausdienst"
                    paused_body: "Pausiert."
                    active_body: "Wieder aktiv."
                """;
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        BehaviorConfig.NotificationMessages msgs = config.behavior().notifications();
        assertEquals("Mausdienst", msgs.title());
        assertEquals("Pausiert.", msgs.pausedBody());
        assertEquals("Wieder aktiv.", msgs.activeBody());
    }

    @Test
    void partialNotificationOverrideKeepsDefaultsForOtherKeys() {
        String yaml = """
                behavior:
                  notifications:
                    paused_body: "Idle now."
                """;
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        BehaviorConfig.NotificationMessages msgs = config.behavior().notifications();
        assertEquals(BehaviorConfig.NotificationMessages.DEFAULT_TITLE, msgs.title());
        assertEquals("Idle now.", msgs.pausedBody());
        assertEquals(BehaviorConfig.NotificationMessages.DEFAULT_ACTIVE_BODY, msgs.activeBody());
    }

    @Test
    void notificationsOmittedFallsBackToDefaults() {
        String yaml = "behavior:\n  notify_on_state_change: true\n";
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals(BehaviorConfig.NotificationMessages.defaults(),
                config.behavior().notifications());
    }

    @Test
    void emptyDocumentFallsBackToDefaults() {
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream("".getBytes(StandardCharsets.UTF_8)));

        assertNotNull(config);
        assertEquals(AppConfig.defaults(), config);
    }

    @Test
    void parsesHumanCurveBlock() {
        String yaml = """
                movement:
                  strategy: "human-curve"
                  human_curve:
                    radius:
                      min: 5
                      max: 12
                    step_pause_ms:
                      min: 4
                      max: 9
                    dwell_ms:
                      min: 200
                      max: 400
                    curvature: 0.7
                """;
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        MovementConfig.HumanCurveConfig hc = config.movement().humanCurve();
        assertEquals(5, hc.radiusMinPx());
        assertEquals(12, hc.radiusMaxPx());
        assertEquals(4L, hc.stepPauseMinMs());
        assertEquals(9L, hc.stepPauseMaxMs());
        assertEquals(200L, hc.dwellMinMs());
        assertEquals(400L, hc.dwellMaxMs());
        assertEquals(0.7, hc.curvature());
    }

    @Test
    void humanCurveOmittedFallsBackToDefaults() {
        String yaml = "movement:\n  strategy: \"human-curve\"\n";
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals(MovementConfig.HumanCurveConfig.defaults(),
                config.movement().humanCurve());
    }

    // ---- random_small config tests ----

    @Test
    void parsesRandomSmallBlock() {
        String yaml = """
                movement:
                  strategy: "random-small"
                  random_small:
                    radius:
                      min: 8
                      max: 20
                    hop_count: 5
                    hop_pause_ms:
                      min: 10
                      max: 30
                    hold_ms: 200
                """;
        MovementConfig.RandomSmallConfig rs = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)))
                .movement().randomSmall();

        assertEquals(8,    rs.radiusMinPx());
        assertEquals(20,   rs.radiusMaxPx());
        assertEquals(5,    rs.hopCount());
        assertEquals(10L,  rs.hopPauseMinMs());
        assertEquals(30L,  rs.hopPauseMaxMs());
        assertEquals(200L, rs.holdMs());
    }

    @Test
    void randomSmallOmittedFallsBackToDefaults() {
        String yaml = "movement:\n  strategy: \"random-small\"\n";
        MovementConfig.RandomSmallConfig rs = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)))
                .movement().randomSmall();

        assertEquals(MovementConfig.RandomSmallConfig.defaults(), rs);
    }

    @Test
    void randomSmallPartialBlockMergesWithDefaults() {
        String yaml = """
                movement:
                  random_small:
                    radius:
                      min: 3
                      max: 7
                """;
        MovementConfig.RandomSmallConfig rs = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)))
                .movement().randomSmall();

        // Explicit radius keys win.
        assertEquals(3, rs.radiusMinPx());
        assertEquals(7, rs.radiusMaxPx());
        // Omitted keys fall back to defaults.
        assertEquals(MovementConfig.RandomSmallConfig.defaults().hopCount(), rs.hopCount());
        assertEquals(MovementConfig.RandomSmallConfig.defaults().holdMs(), rs.holdMs());
    }

    // ---- human_curve preset tests ----

    @Test
    void presetSubtleExpandsToCorrectValues() {
        String yaml = """
                movement:
                  human_curve:
                    preset: subtle
                """;
        MovementConfig.HumanCurveConfig hc = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)))
                .movement().humanCurve();

        MovementConfig.HumanCurveConfig expected =
                MovementConfig.HumanCurvePreset.SUBTLE.config();
        assertEquals(expected, hc);
    }

    @Test
    void presetBalancedExpandsToCorrectValues() {
        String yaml = """
                movement:
                  human_curve:
                    preset: balanced
                """;
        MovementConfig.HumanCurveConfig hc = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)))
                .movement().humanCurve();

        assertEquals(MovementConfig.HumanCurvePreset.BALANCED.config(), hc);
    }

    @Test
    void presetLivelyExpandsToCorrectValues() {
        String yaml = """
                movement:
                  human_curve:
                    preset: lively
                """;
        MovementConfig.HumanCurveConfig hc = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)))
                .movement().humanCurve();

        assertEquals(MovementConfig.HumanCurvePreset.LIVELY.config(), hc);
    }

    @Test
    void presetCaseInsensitive() {
        String yaml = """
                movement:
                  human_curve:
                    preset: SUBTLE
                """;
        MovementConfig.HumanCurveConfig hc = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)))
                .movement().humanCurve();

        assertEquals(MovementConfig.HumanCurvePreset.SUBTLE.config(), hc);
    }

    @Test
    void explicitSubKeyOverridesPreset() {
        String yaml = """
                movement:
                  human_curve:
                    preset: subtle
                    curvature: 0.6
                    radius:
                      min: 30
                      max: 50
                """;
        MovementConfig.HumanCurveConfig hc = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)))
                .movement().humanCurve();

        // curvature and radius are explicitly set — they win over the preset.
        assertEquals(0.6, hc.curvature(), 1e-9);
        assertEquals(30, hc.radiusMinPx());
        assertEquals(50, hc.radiusMaxPx());
        // step_pause_ms and dwell_ms not specified — come from the subtle preset.
        assertEquals(MovementConfig.HumanCurvePreset.SUBTLE.config().stepPauseMinMs(),
                hc.stepPauseMinMs());
        assertEquals(MovementConfig.HumanCurvePreset.SUBTLE.config().dwellMinMs(),
                hc.dwellMinMs());
    }

    @Test
    void unknownPresetFallsBackToDefaultsWithWarnLog() {
        ListAppender<ILoggingEvent> appender = attachLogAppender(ConfigLoader.class);
        try {
            String yaml = """
                    movement:
                      human_curve:
                        preset: turbo
                    """;
            MovementConfig.HumanCurveConfig hc = ConfigLoader.parse(
                    new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)))
                    .movement().humanCurve();

            assertEquals(MovementConfig.HumanCurveConfig.defaults(), hc,
                    "Unknown preset should fall back to hard-coded defaults");

            boolean warnLogged = appender.list.stream()
                    .filter(e -> e.getLevel() == Level.WARN)
                    .map(ILoggingEvent::getFormattedMessage)
                    .anyMatch(m -> m.contains("turbo"));
            assertTrue(warnLogged, "WARN should mention the unknown preset name");
        } finally {
            detachLogAppender(ConfigLoader.class, appender);
        }
    }

    @Test
    void parsesTrayLabelsFullBlock() {
        String yaml = """
                behavior:
                  tray_labels:
                    app_name: "Mausdienst"
                    menu_pause: "Pause"
                    menu_resume: "Fortsetzen"
                    menu_stopped: "Gestoppt"
                    menu_open_log: "Protokolldatei öffnen"
                    menu_start_with_windows: "Mit Windows starten"
                    menu_quit: "Beenden"
                    state_active: "Aktiv"
                    state_paused: "Pausiert"
                    state_stopped: "Gestoppt"
                    autostart_enable_failure: "Aktivierung fehlgeschlagen."
                    autostart_disable_failure: "Deaktivierung fehlgeschlagen."
                """;
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        BehaviorConfig.TrayLabels lbls = config.behavior().trayLabels();
        assertEquals("Mausdienst", lbls.appName());
        assertEquals("Fortsetzen", lbls.menuResume());
        assertEquals("Protokolldatei öffnen", lbls.menuOpenLog());
        assertEquals("Aktiv", lbls.stateActive());
        assertEquals("Aktivierung fehlgeschlagen.", lbls.autostartEnableFailure());
        assertEquals("Deaktivierung fehlgeschlagen.", lbls.autostartDisableFailure());
    }

    @Test
    void partialTrayLabelsOverrideKeepsDefaultsForOtherKeys() {
        String yaml = """
                behavior:
                  tray_labels:
                    app_name: "Custom App"
                    menu_quit: "Exit"
                """;
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        BehaviorConfig.TrayLabels lbls = config.behavior().trayLabels();
        assertEquals("Custom App", lbls.appName());
        assertEquals("Exit", lbls.menuQuit());
        // Unlisted keys fall back to the built-in English defaults.
        assertEquals(BehaviorConfig.TrayLabels.DEFAULT_MENU_PAUSE,       lbls.menuPause());
        assertEquals(BehaviorConfig.TrayLabels.DEFAULT_MENU_OPEN_LOG,    lbls.menuOpenLog());
        assertEquals(BehaviorConfig.TrayLabels.DEFAULT_STATE_ACTIVE,     lbls.stateActive());
        assertEquals(BehaviorConfig.TrayLabels.DEFAULT_AUTOSTART_ENABLE_FAIL,
                lbls.autostartEnableFailure());
    }

    @Test
    void trayLabelsOmittedFallsBackToDefaults() {
        String yaml = "behavior:\n  notify_on_state_change: true\n";
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals(BehaviorConfig.TrayLabels.defaults(), config.behavior().trayLabels());
    }

    // ---- detection validation ----

    @Test
    void nonPositiveInactivityThresholdFallsBackToDefault() {
        String yaml = "detection:\n  inactivity_threshold: 0\n";
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals(DetectionConfig.defaults().inactivityThreshold(),
                config.detection().inactivityThreshold(),
                "Zero inactivity_threshold must fall back to default");
    }

    @Test
    void negativeInactivityThresholdFallsBackToDefault() {
        String yaml = "detection:\n  inactivity_threshold: -30000\n";
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals(DetectionConfig.defaults().inactivityThreshold(),
                config.detection().inactivityThreshold(),
                "Negative inactivity_threshold must fall back to default");
    }

    @Test
    void nonPositiveCheckIntervalFallsBackToDefault() {
        String yaml = "detection:\n  check_interval: 0\n";
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals(DetectionConfig.defaults().checkInterval(),
                config.detection().checkInterval(),
                "Zero check_interval must fall back to default");
    }

    @Test
    void negativeCheckIntervalFallsBackToDefault() {
        String yaml = "detection:\n  check_interval: -1\n";
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals(DetectionConfig.defaults().checkInterval(),
                config.detection().checkInterval(),
                "Negative check_interval must fall back to default");
    }

    @Test
    void zeroSimulatedMovementGraceMsIsAllowed() {
        String yaml = "detection:\n  simulated_movement_grace_ms: 0\n";
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals(0L, config.detection().simulatedMovementGraceMs(),
                "Zero simulated_movement_grace_ms must be accepted as-is");
    }

    @Test
    void negativeSimulatedMovementGraceMsIsClampedToZero() {
        String yaml = "detection:\n  simulated_movement_grace_ms: -500\n";
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals(0L, config.detection().simulatedMovementGraceMs(),
                "Negative simulated_movement_grace_ms must be clamped to 0");
    }

    @Test
    void validDetectionValuesPassThroughUnchanged() {
        String yaml = """
                detection:
                  inactivity_threshold: 10000
                  check_interval: 2000
                  simulated_movement_grace_ms: 500
                """;
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals(10_000L, config.detection().inactivityThreshold());
        assertEquals(2_000L, config.detection().checkInterval());
        assertEquals(500L, config.detection().simulatedMovementGraceMs());
    }

    /**
     * A single WARN must be emitted for each detection field that carries an
     * invalid value, and each message must mention the field name so operators
     * can identify the exact YAML key to fix.
     */
    @Test
    void invalidDetectionValuesProduceWarnLogsNamingTheField() {
        ListAppender<ILoggingEvent> appender = attachLogAppender(ConfigLoader.class);
        try {
            String yaml = """
                    detection:
                      inactivity_threshold: -1
                      check_interval: 0
                      simulated_movement_grace_ms: -500
                    """;
            ConfigLoader.parse(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

            List<String> warnMessages = appender.list.stream()
                    .filter(e -> e.getLevel() == Level.WARN)
                    .map(ILoggingEvent::getFormattedMessage)
                    .toList();

            assertTrue(
                    warnMessages.stream().anyMatch(m -> m.contains("inactivity_threshold")),
                    "Expected WARN mentioning 'inactivity_threshold'; got: " + warnMessages);
            assertTrue(
                    warnMessages.stream().anyMatch(m -> m.contains("check_interval")),
                    "Expected WARN mentioning 'check_interval'; got: " + warnMessages);
            assertTrue(
                    warnMessages.stream().anyMatch(m -> m.contains("simulated_movement_grace_ms")),
                    "Expected WARN mentioning 'simulated_movement_grace_ms'; got: " + warnMessages);
        } finally {
            detachLogAppender(ConfigLoader.class, appender);
        }
    }

    @Test
    void validDetectionFieldsProduceNoWarnLogs() {
        ListAppender<ILoggingEvent> appender = attachLogAppender(ConfigLoader.class);
        try {
            String yaml = """
                    detection:
                      inactivity_threshold: 15000
                      check_interval: 3000
                      simulated_movement_grace_ms: 500
                    """;
            ConfigLoader.parse(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

            long warnCount = appender.list.stream()
                    .filter(e -> e.getLevel() == Level.WARN)
                    .count();
            assertEquals(0, warnCount,
                    "No WARN should be emitted for valid detection values");
        } finally {
            detachLogAppender(ConfigLoader.class, appender);
        }
    }

    @Test
    void missingSectionsKeepDefaults() {
        String yaml = "movement:\n  strategy: \"random-small\"\n";
        AppConfig config = ConfigLoader.parse(
                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));

        assertEquals("random-small", config.movement().strategy());
        // Other sections fall back to defaults.
        assertEquals(DetectionConfig.defaults(), config.detection());
        assertEquals(LoggingConfig.defaults(), config.logging());
        assertEquals(BehaviorConfig.defaults(), config.behavior());
        // Interval window also defaults when not provided.
        assertEquals(MovementConfig.IntervalConfig.defaults(), config.movement().interval());
    }

    // ---- helpers ----

    private static ListAppender<ILoggingEvent> attachLogAppender(Class<?> loggerClass) {
        Logger logger = (Logger) LoggerFactory.getLogger(loggerClass);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        return appender;
    }

    private static void detachLogAppender(Class<?> loggerClass,
                                          ListAppender<ILoggingEvent> appender) {
        Logger logger = (Logger) LoggerFactory.getLogger(loggerClass);
        logger.detachAppender(appender);
        appender.stop();
    }
}
