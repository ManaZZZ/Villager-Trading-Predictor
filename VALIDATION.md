# Universal JAR validation

## 3.0.0

Release: `releases/VTP-3.0.0-fabric-mc26-universal.jar` (1,301,583 bytes), SHA-256 `3c324f9c7162c1648996ad21a9d2aea55809a61a25c80eefa1b57670439874f8`, built on 2026-12-20. The unit tests and the bundle check passed on it. The client suite was not run on this file itself, but its contents are identical to test build 3.0.0.9 except for the version number.

### 3.0.0.9

`build/libs/VTP-3.0.0.9-fabric-mc26-universal.jar` (1,301,592 bytes), SHA-256 `b40689b1c2da72a5851759549d0b063ba2e998c027858a9fe20eb578c386ba21`, built on 2026-12-20, is the newest test build. The 30 unit tests passed on 26.1.2, 26.2, 26.3 and 26.4.1, and the bundle check passed. The full packaged client suite passed on 26.4.1 only. Since 3.0.0.7, described below, only commands, their texts and the code behind `/vtp configure` changed. New checks cover the default level of `/vtp target` and the removed commands.

### 3.0.0.7

`build/libs/VTP-3.0.0.7-fabric-mc26-universal.jar` (1,308,382 bytes), SHA-256 `7c0109db7169742bf8f7a2d5efabd00bc2f9b9e24ca5281276ac27f50a8794f7`, built on 2026-12-20. This is a test build. A release build has another version number inside and therefore another hash.

The 30 unit tests and the full packaged client suite passed on this exact JAR on Minecraft 26.1.2, 26.2, 26.3 and 26.4.1. The bundle check passed. 26.1, 26.1.1 and 26.4 were not run.

New checks cover several worlds on one server, commands with unknown and malformed enchantment names, ambiguous commands, merchants that are not villagers, the search for several targets compared with a plain one, which villagers are saved, and the translation file. A search through 10,000 rounds took 12 to 15 ms for one target and 18 to 25 ms for six.

Not tested: a real proxy, a Realm, a world opened to LAN, other mods such as Sodium or Iris, enchantments added by another mod, and a language other than English.

## 2.2.5

No tests were run. The bundle check passed, and all four implementations compile. The only change since 2.2.4 is the timing of animations.

## 2.2.4

`build/libs/VTP-2.2.4-mc26-universal.jar` (1,239,199 bytes), SHA-256 `a4a0ffe59c55535e3f1902cf13bacac4c18b63cc5a2b4926373cc00248c16144`, built on 2026-12-20.

Only Minecraft 26.4.1 was tested: the unit tests and the full packaged client suite passed on this exact JAR. The bundle check passed, and all four implementations compile. Three earlier runs on the same JAR stopped on mistakes in the new test code, which was corrected; the mod was not changed for them. New checks cover saving HUD settings with Esc and the hotkey, keeping the old value for an invalid number, and the profession menu's wider hover area. The animation back to Settings was checked in single screenshots, not as motion.

## 2.2.3

`build/libs/VTP-2.2.3-mc26-universal.jar` (1,229,730 bytes), SHA-256 `9393255731ea2849f4f32537750a35f2d13e94c261c81050ba5e527349ee47af`, built on 2026-12-20.

Only Minecraft 26.4.1 was tested: the unit tests and the full packaged client suite passed on this exact JAR. The bundle check passed, and all four implementations compile. New checks cover right clicks on favorites, targets and tracked trades, and closing the menu with its own key and the inventory key, also from HUD settings and while a text field has the cursor. The animations were checked in single screenshots taken on the way and at the end, not as motion.

## 2.2.2

`build/libs/VTP-2.2.2-mc26-universal.jar` (1,209,580 bytes), SHA-256 `4acc08580856ac61a400c3e8f24cff3e07d356c0a41845de167e562cedaa7580`, built on 2026-12-20.

Only Minecraft 26.4.1 was tested: 23 unit tests and the full packaged client suite passed on this exact JAR. The bundle check passed, and all four implementations compile. New checks cover right clicks on editable and locked fields, one-button settings and other buttons, and the empty search limit.

## 2.2.1

`build/libs/VTP-2.2.1-mc26-universal.jar` (1,206,216 bytes), SHA-256 `a13de7fda6d20f399962de786df01de7bc03fb1981e3d68f723545bb53ecd36c`, built on 2026-12-20.

Only Minecraft 26.4.1 was tested: 23 unit tests and the full packaged client suite passed on this exact JAR. The bundle check passed, and all four implementations compile. 26.1 to 26.4 were last tested with 2.2.0, described below; 2.2.1 changes favorites only.

The favorites test covers stars by mouse and keyboard, the level they take and bring back, order, trades of other professions, changing to another world's state, and reading them back from `favorites.json`.

## 2.2.0

Validated locally on 2026-12-20 using Java 25, Fabric Loader 0.19.5 (0.20.1 on 26.4 and 26.4.1) and the Fabric API version configured for each runtime in `build.gradle`.

Artifact: `build/libs/VTP-2.2.0-mc26-universal.jar` (1,198,715 bytes), built with `-PreleaseBuild`.

SHA-256: `c9eaa50ee3dd8381748c0983e4d6de672cd0ded87b155d86bb28e4e9e325e113`.

| Minecraft | Selected nested implementation | Unit tests | Packaged client suite |
| --- | --- | --- | --- |
| 26.1 | 2.2.0+mc26.1 | 23 passed | Passed |
| 26.1.1 | 2.2.0+mc26.1 | 23 passed | Passed |
| 26.1.2 | 2.2.0+mc26.1 | 23 passed | Passed |
| 26.2 | 2.2.0+mc26.2 | 23 passed | Passed |
| 26.3 | 2.2.0+mc26.3 | 23 passed | Passed |
| 26.4 | 2.2.0+mc26.4 | 23 passed | Passed |
| 26.4.1 | 2.2.0+mc26.4 | 23 passed | Passed |

All seven client runs loaded this exact artifact, confirmed by its hash in each log. Each run checked that Fabric selected exactly one nested VTP implementation, loaded its actual packaged classes and initializer, used the running game's native V key to open settings, and kept the optional overlay shortcut unbound by default.

The 161 unit-test executions passed. Each client suite also passed:

- Native vanilla parity for 20,000 trade rounds, 12 live rerolls, non-mutating snapshots and repeated selection.
- Trade-codec validation, unsupported conditional-modifier rejection and minimum book prices.
- Remote-login registry reconstruction, all five librarian tiers, 500 forecast rounds, five-book manual calibration, HUD output and session reset.
- Immediate persistent seed input, hidden seed narration, retained observation drafts, captured base prices, no-book and multi-book observations, duplicate prevention and automatic calibration from both GUIs.
- A session over TCP on a real dedicated server: on 26.4.1, 64 generated rounds, 30 exact forecasts, rerolls by others, unseen rerolls, discounts, merchant-screen calibration, all level-ups, and reconnecting with the saved seed and targets. Eleven rounds were reported as uncertain; no wrong position was claimed at any observation.
- The villager picker with real mouse input: opening, choosing, ignored clicks on its icon, and Auto. Four forecast rounds of a picked toolsmith matched the server without a tracked toolsmith, and a picked mason stayed predictable after the tracked one was removed.
- Favorites as they were in 2.2.0: stars on saved targets.
- Seed input: a pasted seed applies at once, a typed one only when typing ends or the page closes, and targets and favorites survive the change.
- The **Not synced** line in Sequence on the dedicated server, shown after a calibration reset and gone after calibrating, for a librarian and a farmer. Impossible `/vtp target` commands are refused there.
- The reroll note on every tab at GUI scales 2 and 3 and at 320×240.
- GUI scales 1/2/3 and 320×240, color controls, targets, HUD sizing, locked books, future tiers and screen fitting.

The registry and calibration tests simulate a remote client. `VtpDedicatedServerGameTest` joins an actual dedicated server on `127.0.0.1`, running in the same process as the client with offline authentication. Trades consumed by other players are generated directly on the server; a second human client, network latency, proxies and modified servers are not covered. Rounds consumed by others are invisible to the client until its next observation.

The bundle verifier passed. It confirmed that release implementations exclude test classes and that bundle and implementations agree on author, links and the MIT license. Local logs are in each module's `build/run/clientGameTest/logs`; unit reports are under each module's `build/reports/tests/test`. Run `gradlew.bat build testAllClients` to repeat validation. The GitHub Actions workflow is configured to run the same checks but was not executed remotely during this change.
