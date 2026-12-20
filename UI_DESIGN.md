# Jade-style interface

VTP's HUD and settings share a dark tooltip palette, thin pixel borders, white shadowed text, native Minecraft item icons and green accents. All dimensions use Minecraft GUI coordinates. The default HUD opacity is 70%; settings panels use 88% over the blurred world, and HUD settings rises to 96% only while an enlarged HUD preview reaches behind it.

## Layout grid

The settings screen is the HUD opened up: a tab strip above free-standing HUD panels, with a native Done button. `VtpUi` holds the shared measurements.

| Measure | GUI pixels |
| --- | --- |
| Panel width | 212, the HUD panel width; two panels and one gap make the 430-pixel maximum |
| Inner padding | 8 |
| Header | 23, with the icon at 7/5, title at 29/9 and emerald 24 from the right, as on the HUD |
| List row | 18 in Targets, Sequence, Trades and the villager picker; 16 on the HUD, in Calibrate and in the enchantment dialog |
| Control height | 20 (18 for segments) |
| Gap between panels | 6 |
| Panel height | 260: a 22-pixel list header, 13 rows and 4 below. The open villager picker (Auto and 13 professions) has the same height, and its rows line up with the lists |
| Villager picker | 26 square, one gap left of the panels; its menu is up to 140 wide, like the list in Trades |

- **Frames:** only panels and action buttons have one. Lists, tabs, level segments, sliders and fields sit directly on the panel.
- **Option rows:** a label on the left and its value on the right. Their highlight reaches 5 pixels past both, as far as a list row's. Left click steps forward, right click back; right click on any editable field empties it, and on a favorite, target or tracked trade removes it. On a trade that is both tracked and a favorite, the row stops tracking and the star removes the favorite.
- **List titles:** where a title stands above rows with icons of their own, a lighter bar and a line set it apart from the first row.
- **Accent color:** marks a target match or the selected choice, and nothing else. Accent-colored text always means a match or successful calibration.
- **Favorites:** every row of the left list in Targets starts with a star, an outline until it is clicked and then filled yellow. Favorites move to the top, closed off by the thin gray line, and show their enchantment level. Saved targets have no stars; that list is short. Nothing else is yellow or star-shaped.
- **Reroll note:** **How rerolls work** stands left of Done on every page and unfolds upwards while hovered or focused. Its first sentence is white because it is the answer most players need.
- **Text colors:** white for values and actions; gray for labels, prefixes, prices and unselected choices; amber for problems; red for invalid input.
- **Prices:** one emerald in the header labels the whole column. Hover it for the base-price explanation. A trade that pays emeralds starts with **Sell** instead of using a second column.
- **Item icons in rows:** used when rows are different items. A list of only enchanted books has none, since they would all look the same.
- **Rounds:** two trades of one round share a single **>**, **+1** or tier marker, drawn on the first row, so each round reads as a group. In Sequence a thin gray line also separates the rounds, because each one goes to a different villager.
- **Enchanted gear:** the HUD names the enchantments and lets the glinting icon name the item; Sequence has room for both. Enchantments that do not fit are counted (**Fire Aspect 1 +2**) instead of cut, so a level never stands next to the wrong name.
- **Other rolled items:** dyed leather and tipped arrows show their real color in the icon. Stew shows its effect on the HUD. Sequence adds the dye's hex value.
- **Villager picker:** the chosen villager's icon unfolds to the left and down into the profession list while hovered, starting with the chosen row where the icon was. It closes when the cursor is more than 4 pixels outside; the highlight and the other rows disappear before the box reaches the icon's size. Clicks on the icon's own spot do nothing until the cursor has left it once, since the Auto row opens underneath. Where the window has no room beside the panels, the icon starts the tab strip and the menu drops below it. Tab and Enter open it for the arrow keys.
- **Disclosure:** target options appear after choosing an enchantment, the full color picker behind Custom, and the HUD timeout or range only for its own rule. Calibrate is hidden in singleplayer, where it has no function.

## Reference analysis

Reference: Snownee/Jade, branch `26.3-fabric`, commit `576c9ecacfaf57599099396a0d42f00b22660951`.

- [JadeIds](https://github.com/Snownee/Jade/blob/576c9ecacfaf57599099396a0d42f00b22660951/src/main/java/snownee/jade/api/JadeIds.java) selects `dark` as the default theme.
- [Dark theme](https://github.com/Snownee/Jade/blob/576c9ecacfaf57599099396a0d42f00b22660951/src/main/resources/assets/jade/jade_themes/dark.json) uses a dark tooltip sprite. Its background is #131313 with #383838 and #242424 frame edges.
- [WailaConfig](https://github.com/Snownee/Jade/blob/576c9ecacfaf57599099396a0d42f00b22660951/src/main/java/snownee/jade/impl/config/WailaConfig.java) defaults to 0.7 overlay alpha and enabled animation.
- [ColorPalette](https://github.com/Snownee/Jade/blob/576c9ecacfaf57599099396a0d42f00b22660951/src/main/java/snownee/jade/api/ui/ColorPalette.java) supplies white primary text, #A0A0A0 secondary text and #55FF55 success text.
- [JadeClient](https://github.com/Snownee/Jade/blob/576c9ecacfaf57599099396a0d42f00b22660951/src/main/java/snownee/jade/JadeClient.java) draws block-breaking progress along the tooltip's bottom edge, retaining and fading its last progress after mining ends.

VTP uses an original primitive renderer and Minecraft item stacks. It does not bundle Jade source, textures or a Jade dependency.

## Current interface

- HUD panels keep matching widths, item icons, and a stationary dark frame. Locked books and multi-book forecasts use individual rows with independent prices and target highlights. The Locked trades and Predicted panels fit together on small screens; fully unlocked masters have no future-tier panel.
- The old HUD Style setting and perimeter sweep animation have been removed.
- HUD visibility changes use a reversible 250 ms fade out / 150 ms fade in. Text, backgrounds and native item-atlas draws share the same opacity; per-draw item tinting leaves inventory and hotbar items unchanged.
- Settings has a World panel (seed, search limit, calibration reset and tracking status) and an Appearance panel (HUD settings, level numerals and accent color). The accent shows eight presets, Hex and Reset; **Custom** unfolds the Paint 3D-inspired picker downwards with the villager picker's timing: the presets move down while the new part appears above them. **Close** folds it again. Where the window is too short for the options and the picker, the options slide up behind the header and **Back** takes the place of **Close**. The expanded picker has a square saturation/brightness area, a horizontal hue strip, a live color chip, English-labelled Red/Green/Blue inputs (0–255), Hex, eight presets and Reset. The square shrinks to fit the 320×240 minimum. Valid RGB/Hex/HSV edits synchronize the other controls without resetting the edited field; incomplete or out-of-range text leaves the last valid accent in place. The hue is retained through achromatic edits. Valid accent edits apply immediately and save when leaving the page. Very dark choices keep their exact decoration color but use a readable tint for text.
- Targets has exactly five level buttons, shown with the price once an enchantment is chosen. Calibrate uses the same five. Saved targets and observed rounds are removed from their own row, with the cross shown on hover or the Delete key. Availability uses the selected enchantment's supported levels; switching to a lower-level enchantment corrects an invalid selection.
- Trades doubles as the picker for tracking: clicking a row toggles it, and a tracked row uses the accent like any other target match. The muted right column shows the share of villagers offering the trade, or **Always**, **Other biomes** when the villager in view comes from the wrong one, and **Never** when the world cannot generate a map's destination. The HUD words these as **Other biomes only** and **Not in this world**. Tiers the mod cannot predict say so in their heading and are not clickable. An enchanted-book row leads to Targets.
- Wording follows what the player can do: **3 rerolls** for Novice, **3rd mason to reach IV** above it. A pool that every villager offers in full shows no rerolls. When Sequence stops after the current trades, its last line says why. Where the biome decides, its first line says what the forecast assumes. On a server whose position is unknown, an amber line above it says **Not synced**.
- The button below the trading screen names its purpose (**Add to calibration**), then reports **Added** or **Calibrated** in place. Calibrate shows the manual form only for villagers that sell books.
- Full rounds take two rows, so they look two rerolls ahead instead of three; this keeps the level preview visible at 1280×720 and GUI scale 2. Unpredictable tiers use one muted row, and the level preview disappears when none of its tiers can be predicted.
- HUD settings is one more HUD panel, docked bottom left at the HUD column's width. The space below the Target panel is always free, so the panel covers none of the HUD at 100% down to 320×240. It contains a 50–200% size slider, on/off, level preview, Librarian trades (Books or All) and visibility controls. Its option rows use the 16-pixel text pitch so the third row still fits below the Target panel at 320×240. The HUD previews the draft size against the unblurred world. If the HUD grows into the panel during a drag, only the slider stays in front until release. Apply and every other way out commit the draft, and only Cancel discards it. An invalid number disables Apply; leaving another way keeps the old number. Reset returns the size to 100%.
- The target price slider offers Cheapest, then 5–64, paired with a small numeric field. Cheapest follows the enchantment and level and reads minimum costs from supported librarian trade definitions, including doubled prices and native cost limits.
- The **When to hide** heading introduces four exclusive visibility rules: Never hide (default), After time (1–3600 seconds since looking/trading), Out of range (1–256 blocks from the selected villager), and Looking only. The choices are shortened to Never, Time, Range and Look, with explanations on hover and full names in narration. The line below completes the sentence or holds the rule's one value.
- Visibility state is reset with the session. Range checks use the live client villager position and hide unloaded villagers. These rules only control presentation, never tracking or prediction state.
- Native button/edit/list input, sounds, narration, and GUI scaling remain. Small hover and focus transitions are retained; the villager picker, reroll note and color picker unfold, and HUD settings slides from the Appearance panel to its corner while the preview comes down from the top edge; leaving plays it backwards. Other frames do not animate. Movements slow down but end at a fixed time (0.18 to 0.28 seconds); only colors approach their target gradually. Input always uses the final positions.
- The menu's own key and the inventory key close the whole menu from any page. A focused text field keeps both as letters; a click beside it leaves the field.

## Validation

Run `gradlew.bat build testAllClients` with Java 25 to check the shared interface on every supported runtime.

Unit tests cover color parsing, RGB/HSV round trips, readable accent text, visibility thresholds, and hover timing. Minecraft tests exercise square picker alignment, horizontal hue dragging, RGB/hex synchronization, 0/255 channel endpoints, invalid RGB/hex input, achromatic hue retention, keyboard hue adjustments, presets, HUD draft cancellation, live resize previews, preference save/reload, all five level buttons, every price stop, typed prices, Mending I at 10, Efficiency V at 17, Frost Walker II at 16, and actual look/range/timeout/never visibility behavior. Dialog and tab layouts are checked at GUI scales 1/2/3, with screenshots at 320×240 GUI pixels. Locked-villager tests cover individual books/prices, future tiers, masters, traded Novices and fitting both panels at GUI scales and size settings. Prediction checks still compare 20,000 vanilla rounds and 12 live rerolls.

See [INGAME_TESTING.md](INGAME_TESTING.md) for the manual checklist.