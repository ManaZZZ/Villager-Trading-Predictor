# Changelog

## 3.0.0

- Servers with several worlds behind one address: give each world a name under **World on this server** in Settings, or with `/vtp world`. Every world has its own seed, targets and calibration. You switch yourself, because a server does not say which world you are in.
- LAN worlds and Realms keep their seed and targets when their address changes. Enter the seed once more after this update.
- All text can be translated with a language file or resource pack. Only English is included.
- `/vtp target` accepts enchantments of other mods, such as `mod:name`, and suggests them. Without a level it now looks for the highest one only. Add level 1 to find any level, as before.
- Removed `/vtp configure`: the mod records trades itself when you open them. Removed `/vtp confirm`: use `/vtp calibrate confirm`.
- `/vtp help` tells maximum and base prices apart.
- **Add to calibration** no longer appears for wandering traders and other merchants that are not villagers.
- Clicking a villager without a profession first no longer makes the mod miss the next villager's trades.
- Searching far ahead for several targets takes about as long as for one.
- Saving after a visit to a large trading hall no longer interrupts the game. Villagers whose trades you never saw are not saved, and each world remembers the last 1,000 villagers.
- The HUD is only worked out again when something changed.
- No more command warnings in the log when you join a world.
- Data packs with random trade prices no longer crash the **Trades** tab or the HUD. Such trades are listed as not predictable.
- Losing the connection no longer risks a crash or the loss of your last changes.
- A target added while its villager is out of range no longer stays on **Waiting for trades**.
- A damaged `servers.json` or `settings.json` is kept as a `.bak` file instead of being overwritten.
- Moving between servers behind a proxy saves your targets and loads the new server's trades.
- Forecasts follow trade changes after `/reload`.
- `/vtp seed` no longer replaces a singleplayer world's own seed.
- Hidden seeds no longer appear in the log, and `/vtp seed` respects **Show/Hide**.
- Works better beside other mods that change item icons or the trading screen.
- **Add to calibration** remembers a recorded round when you resize the window.

## 2.2.5

- Animations no longer tremble just before they finish.

## 2.2.4

- Leaving HUD settings plays its opening animation backwards.
- Every way of leaving HUD settings saves the changes; only **Cancel** discards them.
- The profession menu stays open when the cursor slips just past its edge.
- The titles above lists, such as **Targets**, stand apart from the rows below them.

## 2.2.3

- Right-click a favorite, a target or a tracked trade to remove it.
- The menu also closes with its own hotkey or the inventory key, unless you are typing in a field. Click beside a field to leave it.
- The custom color picker unfolds downwards, like the villager menu.
- HUD settings glides into place, and its HUD preview slides in from the top.

## 2.2.2

- Right-click a text or number field to empty it.
- Right-click a one-button setting to step back through its choices.
- The highlight in Settings surrounds the whole row.
- An empty search limit now means the default of 500.

## 2.2.1

- Favorites moved to the long list in **Targets**: star an enchantment at a level, such as **Efficiency 5**, or any trade to keep it at the top. They carry over to every world and server of the same game profile. Stars set in 2.2.0 are not carried over.

## 2.2.0

**New**

- Predicts and tracks the trades of all 13 professions, not only enchanted books: enchanted gear, dyed leather, tipped arrows, stews, banners and explorer maps included.
- Villager menu beside the settings: pick a profession for **Targets** and **Sequence**, or leave it on **Auto** to follow the villager in front of you.
- Favorites: stars for what you target often.
- **How rerolls work** on every settings page: the workstation only rerolls Novice trades.
- Sequence separates the trades of different villagers and warns when it isn't synced with the server.

**Changed**

- Taller settings window; all professions fit without scrolling.
- The HUD says why a trade can't be offered: **Other biomes only** or **Not in this world**.
- `/vtp target` refuses enchantments and levels that librarians can't sell.
- `/vtp status` no longer shows a hidden seed.
- Now under the MIT license.

**Fixed**

- Targets no longer disappear when you enter or change the world seed on a server.
- Typing a seed no longer applies and saves every digit as a seed of its own.
- Enchantments have the same names everywhere.
