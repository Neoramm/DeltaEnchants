# DeltaEnchants

![Paper](https://img.shields.io/badge/Paper-26.2+-blue)
![Folia](https://img.shields.io/badge/Folia-Supported-brightgreen)
![Java](https://img.shields.io/badge/Java-25-orange)
![Version](https://img.shields.io/badge/Version-1.0.1-purple)
![License](https://img.shields.io/badge/License-GPL--3.0-red)

> **[Leer en español](readme/README.md)**

**DeltaEnchants** is a custom enchantments plugin for **Paper / Folia** that natively registers enchantments into the vanilla game registry and executes their behavior using **MetaCore** and the **Trigger Engine**.

---

## Preview

### Enchantments in action

| Combat & ability effects | Mining & utility effects |
| :---: | :---: |
| ![Goku AA Showcase](assets/goku-aa.gif) | ![X-Ray Showcase](assets/xray.gif) |

### Interactive menus

| Enchantments catalog (`/deltaenchants`) | Alchemist (`/deltaenchants alchemist`) | Tinkerer (`/deltaenchants tinkerer`) |
| :---: | :---: | :---: |
| ![Enchantments menu](assets/menu.png) | ![Alchemist menu](assets/alchemist.png) | ![Tinkerer menu](assets/tinkerer.png) |

---

## Key Features

- **Native Minecraft registry integration**: Enchantments are registered during server bootstrap, integrating seamlessly with the enchanting table, villagers, loot chests, fishing, mob equipment, and anvils.
- **Packet-based tooltips (zero item modification)**: Renders enchantment names, Roman numerals, rarity colors, descriptions, and success/destroy rates directly on the client via packets (`PacketDisplay`), keeping the actual server-side items untouched.
- **25 built-in enchantments**: Ready to use and configurable in individual YAML files (`enchants/*.yml`), covering combat, mining, mobility, survival, and curses.
- **Progression & enchantment economy systems**:
  - **Drag & Drop**: Apply enchanted books by dragging them onto items in your inventory, with optional success and destroy rates.
  - **Enchanter, Tinkerer & Alchemist**: Book shop, trading enchanted items/books for experience or rewards, and combining books with magic dusts.
  - **Special items (`items.yml`)**: *White Scroll*, *Holy White Scroll*, *Black Scroll*, *Transmog Scroll*, *Randomization Scroll*, *Magic Dust*, *Soul Gems*, and *Trackers* (kills, blocks, fish, souls).
  - **Armor Sets & Kits**: Configurable bonuses when wearing set pieces (`sets/`) and claimable kits with a GUI menu (`kits/`).
- **Anvil & enchanting table control**: Configure anvil cost caps (`max-cost`), cost multipliers, rework penalties (`rework-penalty`), and MiniMessage colored item renaming.
- **Compatibility & migration**:
  - Native **Folia** support.
  - Optional **PlaceholderAPI** integration and live performance monitoring with **Spark** (`/debug`).
  - Migration tools from **AdvancedEnchantments** and **EcoEnchants** via MetaCore (`/deltaenchants convert`).
- **Developer API**: Exposes `DeltaEnchantsApi`, `EnchantBuilder`, and `EnchantActivateEvent` to register enchantments and react to activations programmatically.

---

## Requirements & Installation

### Requirements
- **Paper** or **Folia** `26.2+` server
- **Java 25**
- **[MetaCore](https://modrinth.com/plugin/metacore-neoramm)** (required dependency)
- **PlaceholderAPI** (optional)

### Installation
1. Download `MetaCore` and `DeltaEnchants`.
2. Place both `.jar` files in your server's `plugins/` folder.
3. Start the server to generate the default configuration files (`config.yml`, `rarities.yml`, `types.yml`, `vanilla.yml`, `items.yml`, `enchants/`, `menus/`, `kits/`, `sets/`, `lang/`).
4. Customize the files to your liking and run `/deltaenchants reload` (newly added enchantments in the registry require a server restart).

---

## Commands

Main command: `/deltaenchants` (aliases: `/denchants`, `/dench`).

### Players
| Command | Description |
| :--- | :--- |
| `/deltaenchants` / `menu` | Opens the interactive enchantments catalog |
| `/deltaenchants item` | Shows enchantments applicable to the held item |
| `/deltaenchants list` | Lists all loaded enchantments |
| `/deltaenchants info <enchantment>` | Displays details for an enchantment |
| `/deltaenchants descriptions` | Toggles enchantment descriptions in tooltips |
| `/deltaenchants enchanter` | Opens the Enchanter shop |
| `/deltaenchants tinkerer` | Opens the Tinkerer to trade items and books |
| `/deltaenchants alchemist` | Opens the Alchemist to combine books and dusts |
| `/deltaenchants kit [kit]` | Opens the kit menu or claims a kit |
| `/deltaenchants souls [withdraw <amount>]` | Checks souls on the held item or withdraws them into a soul gem |

### Administration
| Command | Description |
| :--- | :--- |
| `/deltaenchants give <players> <enchantment> [level]` | Gives enchanted books |
| `/deltaenchants randombook <players> [rarity]` | Gives a random enchanted book |
| `/deltaenchants giveitem <players> <id> [amount] [value]` | Gives a special item from `items.yml` |
| `/deltaenchants apply <enchantment> [level]` | Applies an enchantment to the held item |
| `/deltaenchants remove <targets> <enchantment>` | Removes an enchantment |
| `/deltaenchants open <players> [item]` | Opens the enchantments menu for other players |
| `/deltaenchants givekit <players> <kit>` | Gives a kit to players |
| `/deltaenchants resetkit <players> <kit>` | Resets a kit's cooldown for players |
| `/deltaenchants giveset <players> <set> [piece]` | Gives pieces of a custom set |
| `/deltaenchants souls set <amount>` | Sets the soul count on the held item |
| `/deltaenchants inspect` | Inspects internal data of the held item |
| `/deltaenchants convert [players]` | Converts legacy AdvancedEnchantments items |
| `/deltaenchants lastchanged` | Shows the most recently modified files |
| `/deltaenchants reload` | Reloads configuration, menus, and behaviors |
| `/forceenchant <targets> <enchantment> [level]` | Enchants ignoring any max level limit |
| `/debug [start\|stop\|status]` | Displays live server and Trigger Engine performance stats |

---

## Main Permissions

| Permission | Description | Default |
| :--- | :--- | :---: |
| `deltaenchants.command.use` | Use `/deltaenchants`, menu, list, and info | `true` |
| `deltaenchants.command.descriptions` | Toggle tooltip descriptions for yourself | `true` |
| `deltaenchants.command.souls` | View and withdraw souls from the held item | `true` |
| `deltaenchants.command.enchanter` | Open the Enchanter | `true` |
| `deltaenchants.command.tinkerer` | Open the Tinkerer | `true` |
| `deltaenchants.command.alchemist` | Open the Alchemist | `true` |
| `deltaenchants.command.kit` | Open the kit menu and claim kits | `true` |
| `deltaenchants.command.admin` | Administrative commands and reload | `op` |
| `deltaenchants.command.forceenchant` | Use `/forceenchant` | `op` |
| `deltaenchants.command.debug` | Use `/debug` | `op` |
| `deltaenchants.menu.take` | Take enchanted books directly from the menu | `op` |
| `deltaenchants.anvil.color` | Use colors when renaming items in an anvil | `op` |

---

## Building

This project uses **Gradle** with **Kotlin** and **Java 25**:

```bash
./gradlew build
```

To run the unit tests:

```bash
./gradlew test
```

---

## License

Distributed under the **GNU General Public License v3.0 (GPL-3.0)**. See [LICENSE](LICENSE) for more details.
