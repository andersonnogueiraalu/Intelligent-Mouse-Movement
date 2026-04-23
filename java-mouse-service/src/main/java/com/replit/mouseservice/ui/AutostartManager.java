package com.replit.mouseservice.ui;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Manages the Windows "Start with Windows" registry entry under
 * {@code HKCU\Software\Microsoft\Windows\CurrentVersion\Run}.
 *
 * <p>Uses the bundled {@code reg.exe} CLI rather than JNI/JNA so we keep
 * the dependency surface tiny. All operations are no-ops on non-Windows
 * hosts and surface a clear boolean result instead of throwing.
 */
public final class AutostartManager {

    private static final Logger log = LoggerFactory.getLogger(AutostartManager.class);

    private static final String RUN_KEY =
            "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run";
    private static final String DEFAULT_VALUE_NAME = "IntelligentMouseService";

    private final String valueName;

    public AutostartManager() {
        this(DEFAULT_VALUE_NAME);
    }

    public AutostartManager(String valueName) {
        this.valueName = valueName;
    }

    /** True only on Windows where {@code reg.exe} is available. */
    public boolean isSupported() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return os.contains("win");
    }

    /** True if the Run key for this app is currently set. */
    public boolean isEnabled() {
        if (!isSupported()) {
            return false;
        }
        try {
            ProcessOutcome out = run("reg", "query", RUN_KEY, "/v", valueName);
            return out.exitCode == 0 && out.stdout.contains(valueName);
        } catch (IOException | InterruptedException e) {
            log.debug("Failed to query autostart registry key.", e);
            return false;
        }
    }

    /**
     * Write the Run key so Windows launches the given command at user logon.
     * The command line should already be quoted as needed.
     */
    public boolean enable(String commandLine) {
        if (!isSupported()) {
            log.debug("Autostart enable requested on non-Windows host — ignoring.");
            return false;
        }
        if (commandLine == null || commandLine.isBlank()) {
            log.warn("Refusing to enable autostart with an empty command line.");
            return false;
        }
        try {
            ProcessOutcome out = run(
                    "reg", "add", RUN_KEY,
                    "/v", valueName,
                    "/t", "REG_SZ",
                    "/d", commandLine,
                    "/f");
            if (out.exitCode == 0) {
                log.info("Autostart enabled — '{}' will run at user logon.", commandLine);
                return true;
            }
            log.warn("reg add failed (exit {}): {}", out.exitCode, out.stdout);
            return false;
        } catch (IOException | InterruptedException e) {
            log.warn("Failed to enable autostart.", e);
            return false;
        }
    }

    /** Remove the Run key entry. Returns true if it is gone afterwards. */
    public boolean disable() {
        if (!isSupported()) {
            return true;
        }
        if (!isEnabled()) {
            return true;
        }
        try {
            ProcessOutcome out = run(
                    "reg", "delete", RUN_KEY, "/v", valueName, "/f");
            if (out.exitCode == 0) {
                log.info("Autostart disabled — Run key '{}' removed.", valueName);
                return true;
            }
            log.warn("reg delete failed (exit {}): {}", out.exitCode, out.stdout);
            return false;
        } catch (IOException | InterruptedException e) {
            log.warn("Failed to disable autostart.", e);
            return false;
        }
    }

    /**
     * Best-effort detection of the launcher executable that should be used
     * for autostart. Prefers the jpackage-installed launcher (set as the
     * {@code jpackage.app-path} system property), falls back to a
     * {@code java -jar} command line pointing at the running JAR.
     */
    public static String detectLauncherCommand() {
        String jpackageApp = System.getProperty("jpackage.app-path");
        if (jpackageApp != null && !jpackageApp.isBlank()) {
            return quote(jpackageApp);
        }

        String javaHome = System.getProperty("java.home");
        Path javaBin = javaHome == null
                ? Paths.get("java.exe")
                : Paths.get(javaHome, "bin", "javaw.exe");
        if (!Files.isRegularFile(javaBin)) {
            javaBin = javaHome == null
                    ? Paths.get("java.exe")
                    : Paths.get(javaHome, "bin", "java.exe");
        }

        String classPath = System.getProperty("java.class.path", "");
        if (!classPath.isEmpty() && !classPath.contains(java.io.File.pathSeparator)) {
            // Single JAR on classpath — almost certainly our shaded jar.
            return quote(javaBin.toAbsolutePath().toString())
                    + " -jar " + quote(Paths.get(classPath).toAbsolutePath().toString());
        }

        return quote(javaBin.toAbsolutePath().toString())
                + " -cp " + quote(classPath)
                + " com.replit.mouseservice.Main";
    }

    private static String quote(String value) {
        if (value.startsWith("\"") && value.endsWith("\"")) {
            return value;
        }
        return "\"" + value + "\"";
    }

    private static ProcessOutcome run(String... command)
            throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(command).redirectErrorStream(true);
        Process p = pb.start();
        StringBuilder stdout = new StringBuilder();
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                stdout.append(line).append('\n');
            }
        }
        if (!p.waitFor(10, TimeUnit.SECONDS)) {
            p.destroyForcibly();
            throw new IOException("reg.exe timed out: " + String.join(" ", command));
        }
        return new ProcessOutcome(p.exitValue(), stdout.toString());
    }

    private record ProcessOutcome(int exitCode, String stdout) {
    }
}
