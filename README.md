# MetaEnchants

![Paper](https://img.shields.io/badge/Paper-26.2+-blue)
![Folia](https://img.shields.io/badge/Folia-Supported-brightgreen)
![Java](https://img.shields.io/badge/Java-25-orange)
![Version](https://img.shields.io/badge/Version-1.0.1-purple)
![License](https://img.shields.io/badge/License-GPL--3.0-red)

> **[Leer en español](readme/README.md)**

**MetaEnchants** is a custom enchantments plugin for **Paper / Folia** that natively registers enchantments into the vanilla game registry and executes their behavior using **MetaCore** and the **Trigger Engine**.

---

## Preview

### Enchantments in action

| Combat & ability effects | Mining & utility effects |
| :---: | :---: |
| ![Goku AA Showcase](assets/goku-aa.gif) | ![X-Ray Showcase](assets/xray.gif) |

### Interactive menus

| Enchantments catalog (`/metaenchants`) | Alchemist (`/metaenchants alchemist`) | Tinkerer (`/metaenchants tinkerer`) |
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
  - Migration tools from **AdvancedEnchantments** and **EcoEnchants** via MetaCore (`/metaenchants convert`).
- **Developer API**: Exposes `MetaEnchantsApi`, `EnchantBuilder`, and `EnchantActivateEvent` to register enchantments and react to activations programmatically.

---

## Requirements & Installation

### Requirements
- **Paper** or **Folia** `26.2+` server
- **Java 25**
- **[MetaCore](libs/MetaCore-1.3.0.jar)** (required dependency)
- **PlaceholderAPI** (optional)

### Installation
1. Download `MetaCore` and `MetaEnchants`.
2. Place both `.jar` files in your server's `plugins/` folder.
3. Start the server to generate the default configuration files (`config.yml`, `rarities.yml`, `types.yml`, `vanilla.yml`, `items.yml`, `enchants/`, `menus/`, `kits/`, `sets/`, `lang/`).
4. Customize the files to your liking and run `/metaenchants reload` (newly added enchantments in the registry require a server restart).

---

## Commands

Main command: `/metaenchants` (aliases: `/menchants`, `/mench`).

### Players
| Command | Description |
| :--- | :--- |
| `/metaenchants` / `menu` | Opens the interactive enchantments catalog |
| `/metaenchants item` | Shows enchantments applicable to the held item |
| `/metaenchants list` | Lists all loaded enchantments |
| `/metaenchants info <enchantment>` | Displays details for an enchantment |
| `/metaenchants descriptions` | Toggles enchantment descriptions in tooltips |
| `/metaenchants enchanter` | Opens the Enchanter shop |
| `/metaenchants tinkerer` | Opens the Tinkerer to trade items and books |
| `/metaenchants alchemist` | Opens the Alchemist to combine books and dusts |
| `/metaenchants kit [kit]` | Opens the kit menu or claims a kit |
| `/metaenchants souls [withdraw <amount>]` | Checks souls on the held item or withdraws them into a soul gem |

### Administration
| Command | Description |
| :--- | :--- |
| `/metaenchants give <players> <enchantment> [level]` | Gives enchanted books |
| `/metaenchants randombook <players> [rarity]` | Gives a random enchanted book |
| `/metaenchants giveitem <players> <id> [amount] [value]` | Gives a special item from `items.yml` |
| `/metaenchants apply <enchantment> [level]` | Applies an enchantment to the held item |
| `/metaenchants remove <targets> <enchantment>` | Removes an enchantment |
| `/metaenchants open <players> [item]` | Opens the enchantments menu for other players |
| `/metaenchants givekit <players> <kit>` | Gives a kit to players |
| `/metaenchants resetkit <players> <kit>` | Resets a kit's cooldown for players |
| `/metaenchants giveset <players> <set> [piece]` | Gives pieces of a custom set |
| `/metaenchants souls set <amount>` | Sets the soul count on the held item |
| `/metaenchants inspect` | Inspects internal data of the held item |
| `/metaenchants convert [players]` | Converts legacy AdvancedEnchantments items |
| `/metaenchants lastchanged` | Shows the most recently modified files |
| `/metaenchants reload` | Reloads configuration, menus, and behaviors |
| `/forceenchant <targets> <enchantment> [level]` | Enchants ignoring any max level limit |
| `/debug [start\|stop\|status]` | Displays live server and Trigger Engine performance stats |

---

## Main Permissions

| Permission | Description | Default |
| :--- | :--- | :---: |
| `metaenchants.command.use` | Use `/metaenchants`, menu, list, and info | `true` |
| `metaenchants.command.descriptions` | Toggle tooltip descriptions for yourself | `true` |
| `metaenchants.command.souls` | View and withdraw souls from the held item | `true` |
| `metaenchants.command.enchanter` | Open the Enchanter | `true` |
| `metaenchants.command.tinkerer` | Open the Tinkerer | `true` |
| `metaenchants.command.alchemist` | Open the Alchemist | `true` |
| `metaenchants.command.kit` | Open the kit menu and claim kits | `true` |
| `metaenchants.command.admin` | Administrative commands and reload | `op` |
| `metaenchants.command.forceenchant` | Use `/forceenchant` | `op` |
| `metaenchants.command.debug` | Use `/debug` | `op` |
| `metaenchants.menu.take` | Take enchanted books directly from the menu | `op` |
| `metaenchants.anvil.color` | Use colors when renaming items in an anvil | `op` |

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
