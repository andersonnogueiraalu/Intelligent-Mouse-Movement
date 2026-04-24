# Intelligent Mouse Movement Service

A production-grade Java background service that prevents Windows
screen lock and hibernation through subtle, configurable mouse movement
simulation.

This is **not** a `while(true) robot.mouseMove(x++, y++)` script. It is
an architecturally clean system designed for real-world deployment:

- **Layered architecture** — Control / Action / State / Configuration
- **Strategy pattern** — pluggable movement algorithms
- **Externalized configuration** — YAML, no recompilation needed
- **Production logging** — SLF4J + Logback with rolling file appender
- **Activity-aware** — does nothing while you are actually using the machine

> Phase 1 of the project roadmap (Robot-based MVP, two strategies,
> randomized scheduling, full configuration) is implemented. Phase 2
> (real OS-level idle detection via JNativeHook) is wired in via
> `LastActivityTracker` and `ActivityDetector` so it can be added
> without touching any other layer. Phases 3 & 4 (system tray, JNA /
> `SendInput`) are out of scope for v1.

---

## Requirements

- **Java 17+**
- **Maven 3.8+**
- A graphical desktop session (Windows, macOS, or X11/Wayland Linux).
  `java.awt.Robot` cannot be created on a headless server.

---

## Build

```bash
mvn clean package
```

This produces a runnable, dependency-shaded JAR:

```
target/intelligent-mouse-service.jar
```

## Run

```bash
java -jar target/intelligent-mouse-service.jar
```

Logs are written both to stdout and to `mouse-service.log` (rolling,
10 MB per file, 14-day history).

Stop the service with `Ctrl+C`. A shutdown hook is registered to leave
the system in a clean state.

### Custom configuration file

```bash
# Place config.yaml in the working directory
java -jar intelligent-mouse-service.jar

# Or point explicitly at an absolute path
java -Dmouseservice.config=/etc/mouse-service/config.yaml \
     -jar intelligent-mouse-service.jar
```

If no override and no working-directory `config.yaml` is present, the
copy bundled inside the JAR is used. If even that is missing, hard-coded
defaults apply.

### Exit codes

| Code | Meaning |
| ---- | ------- |
| `0`  | Clean shutdown (tray Quit or `Ctrl+C`). |
| `1`  | Fatal runtime error after startup (e.g. unhandled exception in the movement loop). |
| `2`  | Configuration error — see the ERROR log line for details, then edit `config.yaml`. |

When the config file contains an invalid value range (e.g. `interval.min > interval.max`
or `radius.min > radius.max`) the service logs a single ERROR line and exits with code 2
**without** printing a Java stack trace:

```
ERROR … Configuration is invalid — cannot start: movement.interval.min (90000) must be <= interval.max (40000)
```

Fix the offending key in `config.yaml` and restart.

---

## Configuration reference

```yaml
movement:
  strategy: "micro-jitter"          # micro-jitter | random-small | human-curve | mixed
  # Optional — only consulted when strategy: "mixed". Equal-weight default if
  # omitted. Weights are positive numbers and normalized internally.
  # mix:
  #   - { name: "micro-jitter", weight: 2 }
  #   - { name: "random-small", weight: 1 }
  #   - { name: "human-curve",  weight: 3 }
  interval:
    min: 40000                      # ms — earliest next move (>= 0, <= max)
    max: 90000                      # ms — latest next move  (>= 0, >= min)
  intensity: "subtle"               # subtle | moderate | visible
  # Tunables for the "random-small" strategy. Optional — omit any subkey to
  # keep the default. Ranges are inclusive; a value is randomised per cycle.
  random_small:
    radius: { min: 5, max: 10 }         # px — outbound distance from rest
    hop_count: 3                        # steps on the outbound (and return) leg
    hop_pause_ms: { min: 20, max: 20 }  # ms between hops (equal min/max → fixed)
    hold_ms: 150                        # ms paused at the apex before returning
  # Tunables for the "human-curve" strategy. Optional — omit any subkey to
  # keep the default. Ranges are inclusive; a value is randomised per cycle.
  human_curve:
    radius: { min: 15, max: 25 }    # px — outbound distance from rest
    step_pause_ms: { min: 8, max: 14 } # ms between sampled points (smaller = faster sweep)
    dwell_ms: { min: 90, max: 180 } # ms paused at the apex before returning
    curvature: 0.45                 # 0.0 = dead straight, ~0.45 = pronounced arc

detection:
  inactivity_threshold: 30000       # idle ms before service activates
  check_interval: 5000              # ms — how often idleness is polled when the
                                    # user is active; smaller values make the service
                                    # react faster once the user stops interacting
  simulated_movement_grace_ms: 750  # ms after each synthetic move during which
                                    # native mouse events are ignored (avoids
                                    # the service mistaking its own moves for
                                    # real user input)

logging:
  level: "INFO"                     # TRACE | DEBUG | INFO | WARN | ERROR
  file: "mouse-service.log"
  max_size: "10MB"

behavior:
  pause_on_user_input: true         # back off the moment user is active
  auto_start: true                  # begin moving on launch
```

### Movement strategies

| Strategy        | Behaviour                                                                                     | Visibility            |
| --------------- | --------------------------------------------------------------------------------------------- | --------------------- |
| `micro-jitter`  | Move +1 px, wait 100 ms, move −1 px                                                           | Imperceptible         |
| `random-small`  | Pick a random direction, step out 5–10 px in 3 hops, hold briefly, step back to origin in 3   | Visible if you watch  |
| `human-curve`   | Sweep along an eased cubic Bezier arc 15–25 px out, dwell briefly, sweep back on a fresh arc | Looks like a real hand |
| `mixed`         | Picks one of the above per cycle using the weights in `movement.mix`. Equal weights across all three if `mix` is omitted. | Varies per cycle |

Add your own by implementing `MovementStrategy` and registering it in
`StrategySelector`.

#### Mixed-strategy rotation

Running the same algorithm every cycle is the easiest signal for fingerprint
heuristics to spot. Setting `strategy: "mixed"` rotates between strategies at
random per cycle, weighted by `movement.mix`:

```yaml
movement:
  strategy: "mixed"
  mix:
    - { name: "micro-jitter", weight: 2 }   # 2/6 ≈ 33% of cycles
    - { name: "random-small", weight: 1 }   # 1/6 ≈ 17% of cycles
    - { name: "human-curve",  weight: 3 }   # 3/6 = 50% of cycles
```

Notes:
- Weights are positive numbers; any scale works (`1,2,1` ≡ `0.25,0.5,0.25`).
- Entries with non-positive weights or unknown names are logged and skipped.
- Omitting `mix` while `strategy: "mixed"` falls back to equal weights across
  all three built-in strategies.
- `mixed` cannot be nested inside its own `mix` list.

### Tuning detection back-off / resume

Two `detection.*` knobs control how quickly the service yields to a real
user and how quickly it resumes after one of its own simulated moves:

| Setting                          | Default | What it controls                                                                                                                                                                                                                                  |
| -------------------------------- | ------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `inactivity_threshold`           | `30000` | How long (ms) the user must be idle before the service starts moving the mouse, and how long it must stay idle after a real keystroke / click before resuming. Raise for longer "leave it alone" windows (e.g. `300000` for a 5-minute back-off). |
| `simulated_movement_grace_ms`    | `750`   | Window (ms) after each synthetic move during which native mouse-move events are ignored. JNativeHook delivers our own moves asynchronously; without this grace the service would think it just saw "real input" and pause itself.                  |

If you notice the service flips to `PAUSED` immediately after every move
(common on remote desktops, virtual machines, or laggy displays), bump
`simulated_movement_grace_ms` to `1000`–`1500`. On snappy local hardware
you can drop it to `250` for tighter responsiveness to genuine input.

### Tuning the random-small look

The `random-small` strategy reads `movement.random_small` for its motion
shape. All sub-keys are optional — omit any to keep the default.

#### Presets (one-liner option)

The fastest way to change the feel is the `preset` key:

```yaml
movement:
  random_small:
    preset: balanced    # subtle | balanced | lively
```

| Preset     | Feel                                                       |
| ---------- | ---------------------------------------------------------- |
| `subtle`   | Tiny 2–5 px nudges, 2 hops, fixed 30 ms pause — barely noticeable. |
| `balanced` | Default feel — 5–10 px, 3 hops, fixed 20 ms pause, 150 ms hold. |
| `lively`   | Bigger 10–20 px hops, 5 steps, 10–25 ms variable pause — clearly visible. |

Any explicit sub-key you add **overrides** the corresponding preset value:

```yaml
movement:
  random_small:
    preset: subtle      # sets all six fields to the subtle defaults…
    hold_ms: 200        # …but this explicit key wins for hold_ms only
```

Resolution order (highest → lowest): explicit sub-key → preset value → hard-coded default.

#### Individual knobs

| Key                    | Default | Accepted range | What it controls |
| ---------------------- | ------- | -------------- | ---------------- |
| `preset`               | *(none)* | `subtle`, `balanced`, `lively` | Named baseline. Overridden by any explicit sub-key below. |
| `radius.min`           | `5`     | `>= 0`, `<= radius.max` | Minimum px the cursor steps away from the rest point each cycle. |
| `radius.max`           | `10`    | `>= 0`, `>= radius.min` | Maximum px — actual distance is chosen at random in `[min, max]`. |
| `hop_count`            | `3`     | `>= 1`         | Number of intermediate steps on the outbound leg (and the same number on return). Higher values make the motion smoother but slower. |
| `hop_pause_ms.min`     | `20`    | `>= 0`, `<= hop_pause_ms.max` | Lower bound (ms) for the delay between each individual hop. |
| `hop_pause_ms.max`     | `20`    | `>= 0`, `>= hop_pause_ms.min` | Upper bound — set equal to `min` for a fixed pause. |
| `hold_ms`              | `150`   | `>= 0`         | How long (ms) the cursor dwells at the apex before returning. |

**Validation behaviour:** Negative `radius`, `hop_pause_ms`, or `hold_ms` values are clamped to
`0` with a WARN log. A `hop_count < 1` is clamped to `1` with a WARN log. A `min > max`
pair (for `radius` or `hop_pause_ms`) is a hard error that prevents startup. An unrecognised
`preset` name is also a hard error — the service exits with code 2 and logs the bad value
plus the list of valid names.

**Example — bigger, more deliberate nudge:**

```yaml
movement:
  strategy: "random-small"
  random_small:
    radius: { min: 10, max: 20 }
    hop_count: 5
    hop_pause_ms: { min: 15, max: 35 }
    hold_ms: 200
```

**Key-omission rules (partial blocks):**

- Omitting `random_small` entirely uses all defaults.
- Providing `random_small` but omitting individual keys (e.g. only `radius`)
  leaves the missing keys at their defaults.
- Setting `hop_pause_ms.min == hop_pause_ms.max` produces a deterministic
  fixed pause rather than a random one.

### Tuning the human-curve look

The `human-curve` strategy reads `movement.human_curve` for its speed and
arc. All sub-keys are optional — omit any to fall back to the default.

#### Presets (one-liner option)

The fastest way to change the feel is the `preset` key:

```yaml
movement:
  human_curve:
    preset: subtle    # subtle | balanced | lively
```

| Preset     | Feel                                    |
| ---------- | --------------------------------------- |
| `subtle`   | Smaller, slower, almost straight arc — barely noticeable. |
| `balanced` | Default feel — moderate arc and pace.  |
| `lively`   | Bigger, snappier, strongly curved — clearly human-looking. |

Any explicit sub-key you add **overrides** the corresponding preset value:

```yaml
movement:
  human_curve:
    preset: subtle       # sets all seven fields to the subtle defaults…
    curvature: 0.45      # …but this explicit key wins for curvature only
```

Resolution order (highest → lowest): explicit sub-key → preset value → hard-coded default.

#### Individual knobs

| Setting              | Default                  | Accepted range                                  | What it controls |
| -------------------- | ------------------------ | ----------------------------------------------- | ---------------- |
| `preset`             | *(none)*                 | `subtle`, `balanced`, `lively`                  | Named baseline. Overridden by any explicit sub-key below. |
| `radius.min`         | `15`                     | `>= 0`, `<= radius.max`                         | Minimum outbound distance (px) from the resting cursor position. |
| `radius.max`         | `25`                     | `>= 0`, `>= radius.min`                         | Maximum outbound distance. Bigger = more visible motion. |
| `step_pause_ms.min`  | `8`                      | `>= 0`, `<= step_pause_ms.max`                  | Lower bound (ms) between sampled points along the Bezier. |
| `step_pause_ms.max`  | `14`                     | `>= 0`, `>= step_pause_ms.min`                  | Upper bound. Smaller values = faster sweep. |
| `dwell_ms.min`       | `90`                     | `>= 0`, `<= dwell_ms.max`                       | Lower bound (ms) at the apex before the inbound leg. |
| `dwell_ms.max`       | `180`                    | `>= 0`, `>= dwell_ms.min`                       | Upper bound. Longer = more "deliberate" arrival. |
| `curvature`          | `0.45`                   | any `double` (typically `0.0`–`1.0`)            | Max perpendicular Bezier control-point offset, as a fraction of segment length. `0.0` = straight, higher = more pronounced arc. |

**Validation behaviour:** Negative bounds for `radius`, `step_pause_ms`, or `dwell_ms` are clamped
to `0` with a WARN log. A `min > max` pair for any of those fields is a hard error that prevents
startup (`ConfigValidationException`).

---

## Architecture

```
com.replit.mouseservice
├── Main                       # JVM entry point + shutdown hook
├── MouseMovementService       # Composition root, lifecycle owner
│
├── config/                    # Layer 4 — externalized configuration
│   ├── AppConfig
│   ├── MovementConfig (+IntervalConfig)
│   ├── DetectionConfig
│   ├── LoggingConfig
│   ├── BehaviorConfig
│   └── ConfigLoader           # YAML -> AppConfig
│
├── state/                     # Layer 3 — service & activity state
│   ├── ServiceState (enum)
│   ├── ServiceStateManager    # thread-safe state machine
│   └── LastActivityTracker    # tracks last real input event (fed by GlobalInputHook)
│
├── action/                    # Layer 2 — OS abstraction
│   ├── MouseController        # interface
│   ├── RobotMouseController   # Phase 1, java.awt.Robot
│   └── NullMouseController    # for tests / headless
│
├── strategy/                  # Movement algorithms (Strategy pattern)
│   ├── MovementStrategy       # interface
│   ├── MicroJitterStrategy
│   ├── RandomSmallMovementStrategy
│   ├── HumanCurveStrategy
│   ├── MixedStrategy          # weighted per-cycle rotation
│   └── StrategySelector       # config -> strategy mapping
│
└── control/                   # Layer 1 — orchestration
    ├── ActivityDetector
    └── MovementScheduler      # ScheduledExecutorService loop
```

Dependencies always point inward (`control` depends on `strategy`,
`action`, `state`, and `config`). Lower layers know nothing about the
ones above them, which keeps each layer independently testable.

---

## Testing

```bash
mvn test
```

The unit tests use `NullMouseController`, so they are safe to run on
headless CI without a display.

---

## Operational notes

### Windows User Account Control (UAC)
The service does not require elevation. It runs entirely as the current
desktop session and only manipulates that session's cursor.

### Antivirus false positives
Synthetic input generation can occasionally trip behaviour-based AV
heuristics. If your endpoint AV flags the JAR, sign it with your
organisation's code-signing certificate or whitelist
`com.replit.mouseservice.*` paths.

### Multi-monitor environments
`java.awt.Robot` operates in virtual-screen coordinates, so the cursor
will simply jitter on whichever monitor it is currently on. No
additional configuration required.

### Performance
At default settings the service performs roughly one movement every
40–90 seconds and otherwise sleeps. Idle CPU is effectively 0 %; resident
memory is well under 50 MB.

---

## Windows installer (one-click `.msi`)

For non-technical users a Maven profile is provided that bundles the
shaded JAR together with a trimmed-down JRE into a self-contained
Windows installer via `jpackage`.

Prerequisites (on a Windows build machine):

- JDK 17+ with `jpackage` on `PATH`
- [WiX Toolset 3.x](https://wixtoolset.org/) (`candle.exe`, `light.exe`)

Build:

```powershell
mvn -Pwindows-installer clean verify
```

The installer is written to:

```
target/installer/IntelligentMouseService-1.0.0.msi
```

The installer:

- Bundles its own JRE — end users do **not** need Java installed.
- Adds a Start-menu shortcut under *"Intelligent Mouse Service"*.
- Offers an optional desktop shortcut.
- Installs per-user (no admin / UAC prompt).
- Cleanly uninstalls via *Settings → Apps → Installed apps*, removing
  the install directory, the tray icon, and the Start-menu entry.
- Removes the *Start with Windows* registry entry on uninstall, leaving
  no trace in `HKCU\…\Run` even if the user had autostart enabled.

### Autostart cleanup on uninstall

If a user enables *Start with Windows* from the tray menu the app
writes a value to:

```
HKCU\Software\Microsoft\Windows\CurrentVersion\Run\IntelligentMouseService
```

Without special handling this entry would survive an MSI uninstall,
showing up as a broken entry in tools like Sysinternals Autoruns.

The MSI includes a WiX custom action that removes this value during
uninstall. The action is implemented via a VBScript snippet embedded
in `src/main/resources/windows-installer/overrides.wxi`. jpackage 17+
picks up this file from `--resource-dir` and includes it inside the
generated `main.wxs`, so it becomes part of the sealed MSI with no
extra tooling required.

Key properties of the action:

| Property | Value | Reason |
|---|---|---|
| `Execute` | `immediate` | Runs in the user's logon session, so `HKCU` resolves to the correct hive |
| `Return` | `ignore` | A missing key does not abort the uninstall |
| Sequence | `Before="InstallInitialize"` with `REMOVE="ALL" AND NOT UPGRADINGPRODUCTCODE` | Runs only during full uninstall (not upgrade); preserves the autostart entry when the user upgrades to a new version |

#### Manual cleanup

If you need to remove the entry outside of the MSI (e.g. after a
manual file-copy install), you can run the launcher directly:

```powershell
IntelligentMouseService.exe --clean-autostart
```

This flag calls the same `AutostartManager.disable()` logic and then
exits immediately without starting the service or the tray icon.

### Code signing (removing SmartScreen warnings)

Without a code-signing certificate Windows SmartScreen will show a
*"Windows protected your PC — Unknown publisher"* warning when users
double-click the downloaded MSI. Signing both the installer and the
bundled launcher `.exe` removes that warning and prevents AV tools from
flagging the binary after installation.

#### What gets signed

The build uses a two-phase jpackage strategy so that **both** artefacts
carry an Authenticode signature:

1. **`IntelligentMouseService.exe`** — the launcher binary created by
   jpackage in the app-image phase, signed *before* it is embedded in
   the MSI.
2. **`IntelligentMouseService-1.0.0.msi`** — the installer itself,
   signed after jpackage seals it.

#### Getting a certificate

| Use-case | Recommended option |
|---|---|
| Public / commercial release | [DigiCert](https://www.digicert.com/signing/code-signing-certificates), [Sectigo](https://sectigo.com/ssl-certificates-tls/code-signing), or [GlobalSign](https://www.globalsign.com/en/code-signing-certificate) OV or EV code-signing certificate (~$300–$500/yr) |
| Internal / enterprise deployment | An OV certificate issued by your organisation's internal CA |
| Local testing (no SmartScreen trust) | A self-signed certificate created with `New-SelfSignedCertificate` in PowerShell; useful to verify the signing pipeline before purchasing a CA-issued cert |

The CA issues a **PFX (PKCS #12) file** containing your private key and
the certificate chain. Store it in a safe location such as a secrets
manager or a CI/CD variable — **never commit it to the repository**.

#### Running a signed build

The `windows-installer` profile uses
[jsign](https://ebourg.github.io/jsign/) — a pure-Java Authenticode
implementation — so signing works on any OS without requiring the
Windows SDK or `signtool.exe`.

Set environment variables before building:

```powershell
# PowerShell (Windows build machine or CI)
$env:CODESIGN_PFX          = "C:\certs\my-certificate.pfx"
$env:CODESIGN_PFX_PASSWORD = "pfx-password-here"
# CODESIGN_ALIAS is optional; only needed if the PFX contains
# more than one certificate entry.
$env:CODESIGN_ALIAS        = ""
```

```bash
# Bash (Linux/macOS CI runner)
export CODESIGN_PFX=/opt/secrets/my-certificate.pfx
export CODESIGN_PFX_PASSWORD=pfx-password-here
```

Then build with `-Dcodesign.skip=false`:

```powershell
mvn -Pwindows-installer -Dcodesign.skip=false clean verify
```

All jpackage and signing steps run in post-`package` lifecycle phases so
the fat JAR (produced by the shade plugin at `package`) is guaranteed to
exist when jpackage reads it:

| Phase | Step |
|---|---|
| `package` | maven-shade-plugin produces the fat JAR |
| `pre-integration-test` | jpackage creates the app-image (EXE + JRE dir) |
| `integration-test` | jsign signs the launcher EXE *(skipped if `codesign.skip=true`)* |
| `post-integration-test` | jpackage packages the (signed) app-image into the MSI |
| `verify` | jsign signs the MSI *(skipped if `codesign.skip=true`)* |

Signatures include an RFC-3161 counter-signature from DigiCert's TSA by
default, so the installer stays trusted after the certificate expires.

To use a different timestamp authority (e.g. Sectigo):

```powershell
mvn -Pwindows-installer -Dcodesign.skip=false `
    -Dcodesign.tsa.url=http://timestamp.sectigo.com `
    clean verify
```

#### Verifying the signature

After a signed build, check both artefacts:

```powershell
# Launcher EXE
Get-AuthenticodeSignature `
    target\app-image\IntelligentMouseService\IntelligentMouseService.exe `
    | Format-List

# MSI installer
Get-AuthenticodeSignature `
    target\installer\IntelligentMouseService-1.0.0.msi | Format-List
```

Both should report `Status: Valid` and show your certificate's *Subject*
and *Thumbprint* fields. With `signtool`:

```powershell
signtool verify /pa /v `
    target\app-image\IntelligentMouseService\IntelligentMouseService.exe
signtool verify /pa /v `
    target\installer\IntelligentMouseService-1.0.0.msi
```

#### Unsigned builds

Omitting `-Dcodesign.skip=false` (or setting `-Dcodesign.skip=true`)
skips both jsign steps. The resulting MSI is fully functional but will
trigger SmartScreen on first run. The build command is the same:

```powershell
mvn -Pwindows-installer clean verify
```

The two jsign executions exit immediately without touching any files
when `codesign.skip=true` (the default), so no certificate is needed.
This is the default for everyday developer builds.

---

### Start with Windows (autostart)

Autostart is intentionally **opt-in** rather than forced on at install
time, so the app never registers itself to run at logon without the
user's consent. Two ways to enable it:

1. **From the tray menu** — right-click the tray icon and tick
   *"Start with Windows"*. This writes a per-user registry entry under
   `HKCU\Software\Microsoft\Windows\CurrentVersion\Run` pointing at the
   installed launcher, and unticking it removes the entry.
2. **Via configuration** — set `behavior.start_with_windows: true` in
   `config.yaml`. On startup the service ensures the registry key is
   present, so deploying the same `config.yaml` to a fleet of machines
   is enough to opt them all in.

The registry is the source of truth: a `false` config value means
"leave existing setting alone", so the tray toggle persists across
restarts. To turn autostart off, untick the tray menu item.

A stale `HKCU` entry pointing at an uninstalled launcher is a silent
no-op at logon (Windows simply skips it).

---

## Roadmap

- **Phase 2** ✅ — JNativeHook integration: real keyboard/mouse
  listener feeds `LastActivityTracker` and drives the activity detector.
- **Phase 3** ✅ — System tray UI: pause / resume / quit, current
  state tooltip, Start-with-Windows toggle, configurable labels.
- **Phase 4** — JNA + Windows `SendInput`: enterprise-grade synthetic
  input that more accurately mimics real human movement.
