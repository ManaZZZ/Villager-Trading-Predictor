# Universal project development

Open the root folder as one Gradle project in IntelliJ IDEA. Java 25 (Gradle itself also runs on Java 25; `gradle/gradle-daemon-jvm.properties` selects an installed JDK 25 automatically) and an initial Internet connection for Minecraft/Fabric dependencies are required.

## Edit shared features once

- `src/main/java`: prediction, calibration, persistence, settings, HUD, commands and keybindings.
- `src/main/resources`: shared assets, translations and implementation metadata templates.
- `src/compat/legacy`: the trade and rendering API adapters shared by 26.1.x and 26.2.
- `src/compat/modern`: the trade codecs, accessors and codec tests shared by 26.3 and 26.4.
- `src/compat/gui-legacy`, `gui-264`: GUI base classes (`VtpScreenBase`, `VtpWidgetBase`, `VtpButtonBase`, `VtpEditBoxBase`, `VtpSliderBase`, `VtpHudElementBase`) and the merchant render hook. In 26.1–26.3 render methods receive the mouse position and partial tick; in 26.4 they come from `GuiGraphicsExtractor`. Shared GUI code overrides `extractScreen`/`extractWidget`/`extractButton` and never the vanilla render methods directly.
- `src/compat/mc261`, `mc262`, `mc263`, `mc264`: the client API boundary for each release line.
- `src/gametest`: shared client regressions. Codec-specific tests live beside their adapters.
- `src/test`: shared unit tests.

The feature sources compile against every target. Keep version-dependent Minecraft calls in `ClientCompat`, `TradeCompat` or the GUI base classes and version-specific mixins in the appropriate adapter folder. A feature fix in the shared source tree reaches every implementation in the next build.

## Text

All wording is in `src/main/resources/assets/villager-trading-predictor/lang/en_us.json`. Code gets it with `VtpText.tr("key", arguments)`; keys omit the prefix `villager-trading-predictor.`. Use `%s` or `%1$s`, and `%%` for a percent sign. Never compare translated text to decide what the mod does. `TranslationTest` fails for missing, unused and malformed entries. Some texts receive more arguments than English needs: professions are passed in lower case and as written, and `hud.tier_nth` gets the English ordinal (`%1$s`) as well as the plain number (`%4$s`). The game tests expect English.

## Build and run

```text
gradlew.bat build
gradlew.bat testAllClients
gradlew.bat :mc264:runClient
gradlew.bat :mc263:runClient
gradlew.bat :mc262:runClient
gradlew.bat :mc261:runClient
```

The distributable is `build/libs/VTP-<version>-fabric-mc26-universal.jar`; `universal` means every Minecraft 26.x line, not every mod loader. Only `-PreleaseBuild` also keeps a permanent copy in `releases/`, so ordinary builds stay out of that folder. Individual module JARs are build intermediates. `mod_version` is the release prefix and `build_number` is the next build counter in `gradle.properties`. With `mod_version=3.0.0`, consecutive packages become `3.0.0.1`, `3.0.0.2`, and so on. `-PreleaseBuild` builds exactly `3.0.0` without using a number, and fails if that version already exists; raise `mod_version` after publishing. The counter is reserved immediately before writing a new universal JAR; a failed package may leave a gap. Builds skip existing filenames and refuse to overwrite an existing artifact. Gradle sync, help, and dry runs do not consume a number. `clean` removes build outputs but preserves `releases/` and the counter. Reference projects are unchanged.

Use `gradlew.bat build testAllClients` in one invocation to run both checks against the same numbered artifact; standalone `testAllClients` packages a new version. For a release, raise `mod_version` above every version in `releases/` and `CHANGELOG.md`, run `gradlew.bat build testAllClients -PreleaseBuild` and publish the JAR from `releases/` under its own name, so that file name and in-game version agree. `build` checks the bundle and runs the same unit tests in seven environments. `testAllClients` launches the actual universal JAR on **26.1, 26.1.1, 26.1.2, 26.2, 26.3, 26.4 and 26.4.1**. Client runs are serialized to keep desktop/GPU use predictable. Test saves, screenshots and configs are isolated under each module's `build/run/clientGameTest`.

The dedicated-server test needs an accepted [Minecraft EULA](https://aka.ms/MinecraftEULA): `eula = true` in root `build.gradle` writes `eula.txt` into the test run directories. Remove it if you do not accept the EULA; that test then cannot start its server.

`mc261`, `mc262`, `mc263` and `mc264` build the four bundled implementations. `test2610`, `test2611` and `test2640` provide older runtime environments only; their binaries are excluded from the universal JAR. All seven test launches use the same four-implementation distributable. The 26.4 module develops against Fabric Loader 0.20.1 (required by its Fabric API); the mod itself still declares `loader_version` as its minimum.

## How one JAR supports different APIs

The outer mod declares four nested implementations with the same VTP mod ID and different Minecraft dependency ranges. It requires exactly the shared release version. [Fabric's nested JAR resolver](https://wiki.fabricmc.net/documentation:fabric_loader#nested_jars) selects the compatible implementation and loads only its initializer and mixins. This uses Fabric's normal dependency resolution, with no custom classloader or runtime bytecode rewriting.

The integration test asserts the selected implementation, its nested origin, the absence of development classes, a single initializer, the game's native V key and the optional unbound overlay shortcut. It logs the outer JAR's SHA-256 so runs can be checked against the identical artifact. The remaining tests compare native vanilla trades, exercise remote-login registries and both calibration workflows, play a session on a real dedicated server (`VtpDedicatedServerGameTest`, port 25599), and check GUI layouts and HUD behavior.

Author, links, license and icon come from `src/main/resources/fabric.mod.json`; the outer bundle copies them, and `verifyBundle` checks that they agree.

## Add another release line

1. Add the target Minecraft and Fabric API versions to the target map in root `build.gradle` and include its module in `settings.gradle`.
2. Reuse existing adapter groups where possible; isolate new API differences under `src/compat`.
3. Add the implementation module to `implementationProjects` and update the outer Minecraft ranges.
4. Include its runtime in the client-test ordering and run `build` and `testAllClients`.
5. Install the newly generated universal JAR, keeping Fabric API matched to the running game.

The existing 26.1.2, 26.2 and 26.3 projects are reference copies. This build reads no sources from them and does not change their files.
