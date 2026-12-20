![Villager Trading Predictor](images/header.png)

**See what a villager will sell before you reroll it.** Pick the trade you want, such as Mending, and the mod counts how many rerolls are left until you get it.

No more breaking and placing a lectern without knowing if the book is 5 or 500 rerolls away.

![The HUD next to a librarian: Mending in 19 rerolls for 14 emeralds](images/hud-librarian.png)

*Mending is 19 rerolls away and costs 14 emeralds. The next three rerolls are listed on the right.*

## Features

- **Countdown to your trade:** choose an enchanted book, its level and a maximum price, and see how many rerolls it takes.
- **Next trades on your screen:** look at a villager to see its upcoming rerolls and prices.
- **Level preview:** see what a villager is expected to offer at higher levels before you level it up.
- **All 13 professions:** enchanted gear, tipped arrows, banners, explorer maps and more, not only books.
- **Favorites:** star the trades you look for often.
- **Your own style:** change the HUD's size and accent color, and when it hides.
- **Singleplayer and multiplayer:** the server does not need the mod.

## Screenshots

**Every profession, with item icons and enchantments**

![The HUD next to a weaponsmith](images/hud-weaponsmith.png)

**Choose what to look for**

![The Targets tab with favorites and saved targets](images/targets.png)

**Look further ahead**

![The Sequence tab with the next trades of a master fletcher](images/sequence.png)

## How to use it

1. Look at a villager.
2. Press **V** to open the menu.
3. Choose the trade you want under **Targets**.
4. Reroll until the countdown reaches it.

In singleplayer, that is all. On a server, you need the world seed and a short setup; see below.

## Requirements

- Minecraft Java Edition **26.1 to 26.4.1**; one file works for all of them
- **Fabric Loader** 0.19.5 or newer (0.20.0 or newer on Minecraft 26.4 and 26.4.1)
- **Fabric API**
- Java 25

## More information

<details>
<summary><b>Setup on a server</b></summary>

1. Press **V**, open **Settings** and enter the world seed. The mod cannot find the seed for you.
2. Open a villager's trades and click **Add to calibration**.
3. Reroll the villager, open its trades and click it again. Repeat without skipping a reroll until the mod has found the match.

The mod now knows where the server is in its list of trades. If other players reroll villagers of the same profession, it can lose its place and will show **Uncertain**. Calibrate again to fix that.

If the server has several worlds, give each one a name under **World on this server** in Settings. Each world keeps its own seed and targets.

Check that the server allows mods like this one.

</details>

<details>
<summary><b>How does it work?</b></summary>

Minecraft decides villager trades with a fixed random sequence that comes from the world seed. Villagers of the same profession and level share one sequence, so the next trades can be calculated. The mod only reads this sequence. It never changes your trades or your world.

Only Novice trades can be rerolled at the workstation. At higher levels, the next trades go to the next villager of that profession to reach the level. For those trades, the mod counts villagers instead of rerolls.

</details>

<details>
<summary><b>What can't it predict?</b></summary>

- Trades changed by data packs or plugins on a server
- Trades with the experimental **Villager Trade Rebalance** turned on
- Discounts: it shows base prices, before discounts and changes in demand
- Where an explorer map leads: it only names the map

</details>

<details>
<summary><b>Commands</b></summary>

Everything you need is in the menu. These are shortcuts; `/vtp help` lists them all.

| Command | What it does |
| --- | --- |
| `/vtp` | Open the menu |
| `/vtp target mending` | Look for Mending |
| `/vtp target sharpness 5 30` | Look for Sharpness 5 for at most 30 emeralds |
| `/vtp toggle` | Show or hide the HUD |
| `/vtp seed <seed>` | Set the world seed on a server |

</details>

## Links

- [Report a bug or suggest something](https://github.com/ManaZZZ/Villager-Trading-Predictor/issues)
- [Source code](https://github.com/ManaZZZ/Villager-Trading-Predictor)

You may use this mod in any modpack. It is released under the MIT license.
