# Villager Trading Predictor

Client-side Fabric mod for Minecraft **26.1.x, 26.2, 26.3 and 26.4.x**, with Java 25. Predicts librarian enchanted books and every other villager trade, and tracks observed offers.

Replace the previous VTP JAR with the single `VTP-<version>-fabric-mc26-universal.jar` from the root `build/libs` directory, together with Fabric Loader 0.19.5 or newer (0.20.0 or newer on 26.4.x, as its Fabric API requires) and Fabric API for your Minecraft version. Fabric automatically selects the matching implementation inside the JAR. The original version-specific projects are preserved; all ongoing development belongs in this project.

Open this folder as one Gradle project in IntelliJ IDEA. Feature code and assets are shared in `src/main`; the small API and mixin adapters are in `src/compat`. See [DEVELOPMENT.md](DEVELOPMENT.md) for the build, test matrix and adding versions.

## How prediction works

Trade sequences are shared by their named RNG sequence, not owned by individual villagers.

- **Singleplayer:** reads immutable snapshots of the integrated server's current sequence state. Reading a snapshot does not generate offers or consume the game's RNG. Snapshots refresh about four times per second while a villager is selected.
- **Multiplayer:** loads vanilla trade definitions from the client's bundled game files and uses the synced enchantments, supplied seed, observed trade packets, and calibration. Other players, unloaded villagers, custom server trades, or altered random-sequence settings can invalidate estimates. An ambiguous observation remains marked **Uncertain**, and Sequence then starts with **Not synced**.
- **Current offers:** come from server observations. Future level offers are conditional forecasts; another villager can consume the shared sequence first.
- **Prices:** forecasts and calibration use base emerald prices, before demand, reputation, curing, or other player-specific adjustments.
- **Tiers:** every profession *and* tier has its own sequence. Only Novice trades can be rerolled at the workstation. Above that, each round goes to the next villager of the profession to reach the tier, so the mod counts villagers instead of rerolls. To get a level's trades, trade with a villager until it reaches that level; to get different ones, level up another villager.
- **Compatibility:** all 65 vanilla profession tiers are supported, including enchantments and prices of gear, potions of tipped arrows, dyes of leather, and effects of suspicious stew. Trade Rebalance, other conditional trades, and random modifiers vanilla does not use disable the forecast for their tier, and it is marked as such. A client cannot verify server-only datapacks; multiplayer assumes vanilla trade definitions.
- **Biomes:** cartographer II and IV and fisherman V offer different trades depending on the villager's biome. Forecasts use the biome of the villager you look at and assume the next ones come from the same biome; one from elsewhere shifts what follows.
- **Explorer maps:** the forecast names the map, not the location. Singleplayer checks which structures the world can generate. Multiplayer assumes that the Overworld has all of them and other dimensions none.

## HUD and settings

The HUD uses Jade-inspired dark tooltip panels with fixed, matching widths, native item icons, and green accents. A compact **>** marks the current trade and stays in place while a pending forecast becomes an observed trade; **+1**, **+2**, and **+3** show further rerolls. The emerald column shows base prices. Locked villagers list each observed book on its own line, with its own price; remaining profession levels appear below under **Predicted**. Both panels fit together when level preview is enabled. Traded Novice villagers use the same locked layout once their XP is known. Ordinary synchronization details are available in the World panel in Settings or `/vtp status`; the HUD only shows a short warning when attention is needed.

**Choose a villager:** hover the icon to the left of the settings panels to open a list of all professions. **Targets** and **Sequence** then show the one you pick, even if you have never met a villager of it. If the villager you last dealt with has that profession, its own current trades are included. **Auto** (default) follows the villager you last looked at or traded with. The choice lasts until you close the game and does not affect the HUD. Picking a profession also opens it in **Trades**.

**Favorites:** in **Targets**, click the star in front of an enchantment or trade in the left list to keep it at the top, such as **Efficiency 5** and **Unbreaking 3**. An enchantment is starred at the level chosen on the right, or else at its highest; clicking the favorite selects that level again. With the list focused, **F** does the same. Each profession shows only its own favorites. They are saved in `config/vtp/favorites.json`, so they are there in every world and server of the same game profile. A favorite is a shortcut, not a target: add or click it to track it.

**How rerolls work:** the button at the bottom left of every page explains, when you hover it, that the workstation only rerolls Novice trades and that higher levels are reached by trading.

**Track any trade:** open **Trades**, choose a profession and click a trade to track it; click again to stop. Each row shows the share of villagers that offer the trade, or **Always** when every villager at that tier does. Enchanted gear has no fixed price, so its row shows none; hover it for the range. Tracking matches the item, whatever its enchantments, dye or potion. **Other biomes** marks trades that only villagers from another biome offer, and **Never** marks maps to places your world cannot generate. For a tracked trade, the HUD says **Other biomes only** or **Not in this world**. **Targets** offers the same trades in a searchable list; for librarians it offers enchanted books instead. It lists the saved targets of the chosen villager with their tier, and counts those for other villagers. The HUD then shows **3 rerolls** for a Novice trade, or **3rd mason to reach IV** for a higher tier, counting every villager of that profession in the world. Book targets search the higher tiers as well when no reroll of the selected librarian finds them. Targets for other professions stay saved but are hidden.

Every profession except the librarian lists all its trades on the HUD, with item icons, two per round, and two rerolls ahead instead of three. Trades you are paid for start with **Sell**. Enchanted gear shows its glinting icon and enchantments; when they do not all fit, **+2** counts the hidden ones and the Sequence tab lists them in full. Librarians list only enchanted books unless **Librarian trades** in HUD settings is set to **All**; the Sequence tab follows the same choice.

Press **V** or run `/vtp` for dark themed Minecraft controls, scrollable item lists, searchable enchantments, and a layout that follows GUI Scale down to the vanilla minimum of 320×240 GUI pixels. Settings panels share the HUD's widths, spacing and icons. In singleplayer the Calibrate tab is hidden because nothing needs calibrating. Settings include a HUD size slider, a level-preview toggle, an accent-color picker, and HUD visibility rules. The old HUD Style option is retired; every panel uses the dark frame. Hover shortened text in the GUI for the full value. Right-click a text or number field to empty it, a one-button setting such as **Levels** to step back, and a favorite, target or tracked trade to remove it. The menu also closes with its own key (**V**) or the inventory key, unless you are typing in a field. List controls support mouse scrolling, dragging the scrollbar, and keyboard navigation.
Panels that open, such as the villager menu, the color picker and HUD settings, unfold or slide into place; other borders stay still. Hover and selection highlights ease in; prediction text updates immediately. Choose an enchantment in Targets to show its options: five level buttons, with unavailable levels disabled, and a maximum price. To remove a saved target or observed round, hover its row and click the cross, or select it and press Delete. The price slider has **Cheapest**, then every price from **5–64**; the adjacent box also accepts a typed maximum from 1–64. Cheapest updates for the selected enchantment and level and saves the calculated limit into the target: for example, Mending I costs 10 emeralds before discounts. The default maximum of 64 accepts all vanilla book prices. Unsupported trade definitions have no automatic minimum. See [the design notes and Jade references](UI_DESIGN.md).

Choose **Settings → HUD settings** to adjust the HUD beside a live preview. The panel sits in the free space below the Target panel, with size first, then the on/off toggle, level preview, **Librarian trades** (Books or All) and **When to hide** rules. The selected rule is explained below the choices. The size slider runs from 50–200% (default 100%). It previews the HUD immediately against the unblurred world. If the HUD grows into the panel while you drag, everything except the slider steps aside until you release it. If no villager is selected, the panel is marked **Sample** and the HUD shows example data. Every way of leaving saves the HUD options, including Esc, **V** and the inventory key; only **Cancel** discards them. The percentage multiplies Minecraft GUI Scale; large panels fit the screen, and the level preview appears when there is room. The merchant-screen target display keeps its native size.

**Accent color** in Settings offers eight presets, a **Hex** field and Reset. Choose **Custom** to unfold the full picker downwards in the same panel: a square saturation/brightness area, a horizontal hue strip, and English-labelled **Red**, **Green** and **Blue** (0–255) fields. **Close** (**Back** in small windows) returns to the presets. RGB, Hex and dragging stay synchronized; arrow keys make fine adjustments to the color area and hue strip. The layout adapts to smaller GUI scales. Valid edits apply immediately and save when leaving settings. Very dark colors use a lighter tint for accent text.

The visibility choices in **HUD settings** are:

- **Never hide** (default): retain the last selected villager's HUD.
- **After time**: hide 1–3600 seconds after you stop looking at or trading with that villager.
- **Out of range**: show only within 1–256 blocks of the selected villager; hide when it is unloaded.
- **Looking only**: show only while your crosshair points at the selected villager.

Visibility changes fade the entire HUD (including text and item icons) out over 250 ms and back in over 150 ms. Reversing direction continues from the current opacity. These rules affect the world HUD. F1 and other screens suppress it normally, except for the HUD settings preview; the merchant screen keeps its own compact target display. Hiding never clears predictions, targets, or tracking.

## Commands

| Command | Purpose |
| --- | --- |
| `/vtp` | Open settings |
| `/vtp help` | List the commands |
| `/vtp seed` | Show the seed, unless it is hidden in Settings |
| `/vtp seed <seed>` | Set the multiplayer seed; saved for that server |
| `/vtp world` | List the worlds you named on this server |
| `/vtp world use <name>` | Add a world or switch to it; see [Servers with several worlds](#servers-with-several-worlds) |
| `/vtp world main` / `remove <name>` | Go back to the main world / forget a world and its seed |
| `/vtp target` | List your targets |
| `/vtp target <enchantment> [level] [maxPrice]` | Add an enchanted-book target that librarians can sell, at its highest level unless you give one. Higher levels than the one you give count as well, so level 1 finds any; other trades are tracked from the Trades tab. Enchantments of other mods need their full name, such as `mod:name` |
| `/vtp target remove <index>` / `clear` | Remove one target / all targets |
| `/vtp maxrerolls <number>` | Set search depth (up to 10,000) |
| `/vtp toggle` | Toggle the HUD |
| `/vtp calibrate <enchantment> [level] [basePrice]; ...` | Match consecutive observed rounds; level 1 unless you give one |
| `/vtp calibrate none` | Match an observed round without an enchanted book |
| `/vtp calibrate confirm <round>` | Confirm a current candidate for the same villager |
| `/vtp calibrate reset` | Clear multiplayer alignment |
| `/vtp status` | Show selected villager, tracking status, position, and the seed unless it is hidden in Settings |
| `/vtp debug true` / `false` | For bug reports: write every observation to the game log |

Calibration is unnecessary in singleplayer. In multiplayer it works for every profession. Professions with few different trades need more rounds. Tiers where every villager offers the same trades need none. Above Novice only a single round can be recorded, which is often not enough for a unique match. In multiplayer, open the villager's trades first. If more than one candidate remains, record more consecutive rerolls from the same villager and profession level. Separate rounds with commas or semicolons; multiple books from one trade screen are not separate rounds.

The World seed field in Settings retains the active seed. A pasted seed applies immediately, a typed one when you stop typing or close the page, and both are saved for that server. Your targets stay when the seed changes; invalid or unfinished input keeps the previous active seed. Seeds are hidden by default, with a **Show/Hide** button and a saved visibility preference. Hidden seeds are also masked in narration.

An unfinished Calibrate form keeps its enchantment, level, and price text for **60 seconds after leaving the menu**, so you can check the villager and return. Drafts belong to the same villager, profession level, seed, and session. Added observations remain in that villager's list until cleared or the context changes.

On multiplayer, **Add to calibration** below any villager's trading screen records the received round and its base prices with one click, including rounds without a book. It needs the world seed. The form in the Calibrate tab is only for librarians. Multiple books stay together in one round. Newly unlocked tiers can be captured when the previous level was observed. Reopening unchanged offers or clicking twice keeps one observation. Both this button and the manual form check calibration after each addition: a unique match applies automatically and reports **Sequence calibrated**. The merchant button also turns green and reads **Calibrated**; ambiguous matches request another reroll.

**V** opens settings while in the world. **Toggle VTP Overlay** is available in Options → Controls → Key Binds, unbound by default. HUD visibility can also be controlled in HUD settings or with `/vtp toggle`. Multiplayer sequence alignment uses observations and calibration.

## Servers with several worlds

Some servers have several worlds behind one address, such as a survival and a resource world, each with its own seed. A server does not tell the mod which one you are in. Give each world a name under **World on this server** in Settings, or with `/vtp world use <name>`, and set its seed. The mod then keeps the seed, targets and calibration of each world apart. Switch there whenever you change worlds; the mod goes back to the last one when you reconnect. Anything saved before belongs to the **Main world**.

Worlds opened to LAN and Realms are recognized by their name, because their address changes.

## Translations

The wording is in `assets/villager-trading-predictor/lang/en_us.json`. Add a file for another language beside it, or in a resource pack. Names of enchantments, items, professions and levels come from Minecraft.

## Saved state

World/server identity and seed jointly identify saves in `config/vtp`. Each world keeps the last 1,000 villagers whose trades you saw. Writes use an atomic replacement and background writer. Existing seed-only saves are retained; their targets are imported, but their inferred trade history and offsets require fresh observation/calibration. Trade targets and complete observed tiers are stored in the same file format; older versions of the mod ignore them. Reconnecting starts multiplayer alignment as unverified because the server may have advanced while disconnected.

## Testing and building

See [the in-game test guide](INGAME_TESTING.md).

With Java 25 selected:

```text
gradlew.bat build
gradlew.bat testAllClients
gradlew.bat :mc264:runClient
gradlew.bat :mc263:runClient
```

Each client test compares 20,000 trade rounds against vanilla, checks live rerolls, and exercises every UI tab at multiple GUI scales, including 320×240. A further test compares every tier of all 13 professions with vanilla, in every biome where that matters, levels real masons until the predicted one receives a tracked trade, and covers trade targets, their saving, and the HUD options. Another lets vanilla search a normally generated world for explorer maps and compares the trades. Adapter tests cover native item modifiers, conditional-modifier rejection and minimum book prices. The multiplayer regression rebuilds registries through the remote login codecs, disables integrated-server access, and checks all five librarian tiers, 500 forecast rounds, five-book manual calibration, both observation workflows, the HUD, and session resets. Another test joins a real dedicated server on `127.0.0.1` and compares forecasts with the trades that server generates, including other players' rerolls, discounts, calibration, level-ups and reconnecting. Screenshots are saved under each test module's `build/run/clientGameTest/screenshots`. Test code is excluded from the release JAR. See [VALIDATION.md](VALIDATION.md) for the tested artifact and results.

`build` compiles and checks every supported target and produces one distributable JAR in the root `build/libs`. The version combines `mod_version` and an automatic `build_number` from `gradle.properties`: for example, `3.0.0.1`, then `3.0.0.2`. Add `-PreleaseBuild` for the JAR you publish: its version is exactly `mod_version`, such as `3.0.0`. Each other packaged universal JAR reserves the next number. Only release builds are also saved in `releases/`, which survives `gradlew.bat clean`. Existing JARs are never overwritten. Run `gradlew.bat build testAllClients` together to build and test the same numbered artifact. The original projects are unchanged. `testAllClients` launches the packaged JAR on 26.1, 26.1.1, 26.1.2, 26.2, 26.3, 26.4 and 26.4.1, checking that only the matching nested implementation loads. Client tests require a graphical desktop and create isolated worlds under each test module's `build/run/clientGameTest` directory.

## License

[MIT](LICENSE). You may use, change and share this mod, including in modpacks, as long as the license text stays with it.
