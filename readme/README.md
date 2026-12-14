# DeltaEnchants

![Paper](https://img.shields.io/badge/Paper-26.2+-blue)
![Folia](https://img.shields.io/badge/Folia-Supported-brightgreen)
![Java](https://img.shields.io/badge/Java-25-orange)
![Version](https://img.shields.io/badge/Version-1.0.1-purple)
![License](https://img.shields.io/badge/License-GPL--3.0-red)

> **[Read in English](../README.md)**

**DeltaEnchants** es un plugin de encantamientos personalizados para **Paper / Folia** que registra encantamientos de forma nativa en el registro del juego (*vanilla registry*) y ejecuta su comportamiento mediante **MetaCore** y el **Trigger Engine**.

---

## Vista previa

### Encantamientos en acción

| Efectos de combate y habilidades | Efectos de minería y utilidad |
| :---: | :---: |
| ![Demostración Goku AA](../assets/goku-aa.gif) | ![Demostración X-Ray](../assets/xray.gif) |

### Menús interactivos

| Catálogo de encantamientos (`/deltaenchants`) | Alquimista (`/deltaenchants alchemist`) | Tinkerer (`/deltaenchants tinkerer`) |
| :---: | :---: | :---: |
| ![Menú de encantamientos](../assets/menu.png) | ![Menú del Alquimista](../assets/alchemist.png) | ![Menú del Tinkerer](../assets/tinkerer.png) |

---

## Características principales

- **Registro nativo en Minecraft**: Los encantamientos se registran durante el *bootstrap* del servidor, integrándose directamente con la mesa de encantamientos, aldeanos, cofres de botín, pesca, equipamiento de mobs y yunque.
- **Tooltips por paquetes (sin modificar ítems)**: Renderiza nombres, numerales romanos, colores por rareza, descripciones y tasas de éxito/destrucción directamente en el cliente mediante paquetes (`PacketDisplay`), manteniendo los ítems intactos en el servidor.
- **25 encantamientos incluidos**: Listos para usar y configurables en archivos YAML individuales (`enchants/*.yml`), incluyendo encantamientos de combate, minería, movilidad, supervivencia y maldiciones.
- **Sistemas de progresión y economía de encantamientos**:
  - **Drag & Drop**: Aplica libros encantados arrastrándolos sobre el ítem en el inventario, con soporte opcional de tasas de éxito y destrucción.
  - **Enchanter, Tinkerer y Alchemist**: Tienda de libros, intercambio de ítems/libros por experiencia o recompensas, y combinación de libros y polvos mágicos.
  - **Ítems especiales (`items.yml`)**: *White Scroll*, *Holy White Scroll*, *Black Scroll*, *Transmog Scroll*, *Randomization Scroll*, *Magic Dust*, *Soul Gems* y *Trackers* (kills, bloques, pesca, almas).
  - **Sets de armadura y Kits**: Bonificaciones configurables al equipar piezas (`sets/`) y kits reclamables con menú (`kits/`).
- **Control del yunque y mesa de encantamientos**: Configura el límite de coste del yunque (`max-cost`), multiplicadores, penalización por re-trabajo (`rework-penalty`) y renombrado con colores MiniMessage.
- **Compatibilidad y migración**:
  - Soporte nativo para **Folia**.
  - Integración opcional con **PlaceholderAPI** y monitoreo de rendimiento con **Spark** (`/debug`).
  - Herramientas de migración desde **AdvancedEnchantments** y **EcoEnchants** a través de MetaCore (`/deltaenchants convert`).
- **API para desarrolladores**: Expone `DeltaEnchantsApi`, `EnchantBuilder` y `EnchantActivateEvent` para registrar encantamientos y reaccionar a sus activaciones por código.

---

## Requisitos e instalación

### Requisitos
- Servidor **Paper** o **Folia** `26.2+`
- **Java 25**
- **[MetaCore](https://modrinth.com/plugin/metacore-neoramm)** (dependencia obligatoria)
- **PlaceholderAPI** (opcional)

### Instalación
1. Descarga `MetaCore` y `DeltaEnchants`.
2. Coloca ambos archivos `.jar` en la carpeta `plugins/` de tu servidor.
3. Inicia el servidor para generar los archivos de configuración por defecto (`config.yml`, `rarities.yml`, `types.yml`, `vanilla.yml`, `items.yml`, `enchants/`, `menus/`, `kits/`, `sets/`, `lang/`).
4. Personaliza los archivos según tus necesidades y ejecuta `/deltaenchants reload` (los nuevos encantamientos agregados al registro requieren reiniciar el servidor).

---

## Comandos

Comando principal: `/deltaenchants` (aliases: `/denchants`, `/dench`).

### Jugadores
| Comando | Descripción |
| :--- | :--- |
| `/deltaenchants` / `menu` | Abre el catálogo interactivo de encantamientos |
| `/deltaenchants item` | Muestra los encantamientos aplicables al ítem en mano |
| `/deltaenchants list` | Lista todos los encantamientos cargados |
| `/deltaenchants info <encantamiento>` | Muestra los detalles de un encantamiento |
| `/deltaenchants descriptions` | Activa o desactiva las descripciones en los tooltips |
| `/deltaenchants enchanter` | Abre la tienda del Enchanter |
| `/deltaenchants tinkerer` | Abre el Tinkerer para intercambiar ítems y libros |
| `/deltaenchants alchemist` | Abre el Alquimista para combinar libros y polvos |
| `/deltaenchants kit [kit]` | Abre el menú de kits o reclama un kit |
| `/deltaenchants souls [withdraw <cantidad>]` | Consulta las almas del ítem en mano o retíralas en una gema |

### Administración
| Comando | Descripción |
| :--- | :--- |
| `/deltaenchants give <jugadores> <encantamiento> [nivel]` | Entrega libros encantados |
| `/deltaenchants randombook <jugadores> [rareza]` | Entrega un libro encantado aleatorio |
| `/deltaenchants giveitem <jugadores> <id> [cantidad] [valor]` | Entrega un ítem especial de `items.yml` |
| `/deltaenchants apply <encantamiento> [nivel]` | Aplica un encantamiento al ítem en mano |
| `/deltaenchants remove <objetivos> <encantamiento>` | Remueve un encantamiento |
| `/deltaenchants open <jugadores> [item]` | Abre el menú de encantamientos a otros jugadores |
| `/deltaenchants givekit <jugadores> <kit>` | Entrega un kit a jugadores |
| `/deltaenchants resetkit <jugadores> <kit>` | Reinicia el tiempo de espera de un kit |
| `/deltaenchants giveset <jugadores> <set> [pieza]` | Entrega piezas de un set personalizado |
| `/deltaenchants souls set <cantidad>` | Establece las almas del ítem en mano |
| `/deltaenchants inspect` | Inspecciona los datos internos del ítem en mano |
| `/deltaenchants convert [jugadores]` | Convierte ítems heredados de AdvancedEnchantments |
| `/deltaenchants lastchanged` | Muestra los últimos archivos modificados |
| `/deltaenchants reload` | Recarga la configuración, menús y comportamientos |
| `/forceenchant <objetivos> <encantamiento> [nivel]` | Encanta ignorando el nivel máximo |
| `/debug [start\|stop\|status]` | Muestra estadísticas en vivo del servidor y del Trigger Engine |

---

## Permisos principales

| Permiso | Descripción | Por defecto |
| :--- | :--- | :---: |
| `deltaenchants.command.use` | Usar `/deltaenchants`, menú, lista e info | `true` |
| `deltaenchants.command.descriptions` | Activar/desactivar descripciones en tooltips | `true` |
| `deltaenchants.command.souls` | Ver y retirar almas del ítem en mano | `true` |
| `deltaenchants.command.enchanter` | Abrir el Enchanter | `true` |
| `deltaenchants.command.tinkerer` | Abrir el Tinkerer | `true` |
| `deltaenchants.command.alchemist` | Abrir el Alquimista | `true` |
| `deltaenchants.command.kit` | Abrir el menú de kits y reclamar kits | `true` |
| `deltaenchants.command.admin` | Comandos administrativos y recarga | `op` |
| `deltaenchants.command.forceenchant` | Usar `/forceenchant` | `op` |
| `deltaenchants.command.debug` | Usar `/debug` | `op` |
| `deltaenchants.menu.take` | Tomar libros directamente desde el menú | `op` |
| `deltaenchants.anvil.color` | Usar colores al renombrar ítems en el yunque | `op` |

---

## Compilación

Este proyecto utiliza **Gradle** con **Kotlin** y **Java 25**:

```bash
./gradlew build
```

Para ejecutar las pruebas unitarias:

```bash
./gradlew test
```

---

## Licencia

Distribuido bajo la licencia **GNU General Public License v3.0 (GPL-3.0)**. Consulta el archivo [LICENSE](../LICENSE) para más detalles.
