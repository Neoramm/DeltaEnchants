# MetaEnchants

![Paper](https://img.shields.io/badge/Paper-26.2+-blue)
![Folia](https://img.shields.io/badge/Folia-Supported-brightgreen)
![Java](https://img.shields.io/badge/Java-25-orange)
![Version](https://img.shields.io/badge/Version-1.0.1-purple)
![License](https://img.shields.io/badge/License-GPL--3.0-red)

> **[Read in English](../README.md)**

**MetaEnchants** es un plugin de encantamientos personalizados para **Paper / Folia** que registra encantamientos de forma nativa en el registro del juego (*vanilla registry*) y ejecuta su comportamiento mediante **MetaCore** y el **Trigger Engine**.

---

## Vista previa

### Encantamientos en acción

| Efectos de combate y habilidades | Efectos de minería y utilidad |
| :---: | :---: |
| ![Demostración Goku AA](../assets/goku-aa.gif) | ![Demostración X-Ray](../assets/xray.gif) |

### Menús interactivos

| Catálogo de encantamientos (`/metaenchants`) | Alquimista (`/metaenchants alchemist`) | Tinkerer (`/metaenchants tinkerer`) |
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
  - Herramientas de migración desde **AdvancedEnchantments** y **EcoEnchants** a través de MetaCore (`/metaenchants convert`).
- **API para desarrolladores**: Expone `MetaEnchantsApi`, `EnchantBuilder` y `EnchantActivateEvent` para registrar encantamientos y reaccionar a sus activaciones por código.

---

## Requisitos e instalación

### Requisitos
- Servidor **Paper** o **Folia** `26.2+`
- **Java 25**
- **[MetaCore](../libs/MetaCore-1.3.0.jar)** (dependencia obligatoria)
- **PlaceholderAPI** (opcional)

### Instalación
1. Descarga `MetaCore` y `MetaEnchants`.
2. Coloca ambos archivos `.jar` en la carpeta `plugins/` de tu servidor.
3. Inicia el servidor para generar los archivos de configuración por defecto (`config.yml`, `rarities.yml`, `types.yml`, `vanilla.yml`, `items.yml`, `enchants/`, `menus/`, `kits/`, `sets/`, `lang/`).
4. Personaliza los archivos según tus necesidades y ejecuta `/metaenchants reload` (los nuevos encantamientos agregados al registro requieren reiniciar el servidor).

---

## Comandos

Comando principal: `/metaenchants` (aliases: `/menchants`, `/mench`).

### Jugadores
| Comando | Descripción |
| :--- | :--- |
| `/metaenchants` / `menu` | Abre el catálogo interactivo de encantamientos |
| `/metaenchants item` | Muestra los encantamientos aplicables al ítem en mano |
| `/metaenchants list` | Lista todos los encantamientos cargados |
| `/metaenchants info <encantamiento>` | Muestra los detalles de un encantamiento |
| `/metaenchants descriptions` | Activa o desactiva las descripciones en los tooltips |
| `/metaenchants enchanter` | Abre la tienda del Enchanter |
| `/metaenchants tinkerer` | Abre el Tinkerer para intercambiar ítems y libros |
| `/metaenchants alchemist` | Abre el Alquimista para combinar libros y polvos |
| `/metaenchants kit [kit]` | Abre el menú de kits o reclama un kit |
| `/metaenchants souls [withdraw <cantidad>]` | Consulta las almas del ítem en mano o retíralas en una gema |

### Administración
| Comando | Descripción |
| :--- | :--- |
| `/metaenchants give <jugadores> <encantamiento> [nivel]` | Entrega libros encantados |
| `/metaenchants randombook <jugadores> [rareza]` | Entrega un libro encantado aleatorio |
| `/metaenchants giveitem <jugadores> <id> [cantidad] [valor]` | Entrega un ítem especial de `items.yml` |
| `/metaenchants apply <encantamiento> [nivel]` | Aplica un encantamiento al ítem en mano |
| `/metaenchants remove <objetivos> <encantamiento>` | Remueve un encantamiento |
| `/metaenchants open <jugadores> [item]` | Abre el menú de encantamientos a otros jugadores |
| `/metaenchants givekit <jugadores> <kit>` | Entrega un kit a jugadores |
| `/metaenchants resetkit <jugadores> <kit>` | Reinicia el tiempo de espera de un kit |
| `/metaenchants giveset <jugadores> <set> [pieza]` | Entrega piezas de un set personalizado |
| `/metaenchants souls set <cantidad>` | Establece las almas del ítem en mano |
| `/metaenchants inspect` | Inspecciona los datos internos del ítem en mano |
| `/metaenchants convert [jugadores]` | Convierte ítems heredados de AdvancedEnchantments |
| `/metaenchants lastchanged` | Muestra los últimos archivos modificados |
| `/metaenchants reload` | Recarga la configuración, menús y comportamientos |
| `/forceenchant <objetivos> <encantamiento> [nivel]` | Encanta ignorando el nivel máximo |
| `/debug [start\|stop\|status]` | Muestra estadísticas en vivo del servidor y del Trigger Engine |

---

## Permisos principales

| Permiso | Descripción | Por defecto |
| :--- | :--- | :---: |
| `metaenchants.command.use` | Usar `/metaenchants`, menú, lista e info | `true` |
| `metaenchants.command.descriptions` | Activar/desactivar descripciones en tooltips | `true` |
| `metaenchants.command.souls` | Ver y retirar almas del ítem en mano | `true` |
| `metaenchants.command.enchanter` | Abrir el Enchanter | `true` |
| `metaenchants.command.tinkerer` | Abrir el Tinkerer | `true` |
| `metaenchants.command.alchemist` | Abrir el Alquimista | `true` |
| `metaenchants.command.kit` | Abrir el menú de kits y reclamar kits | `true` |
| `metaenchants.command.admin` | Comandos administrativos y recarga | `op` |
| `metaenchants.command.forceenchant` | Usar `/forceenchant` | `op` |
| `metaenchants.command.debug` | Usar `/debug` | `op` |
| `metaenchants.menu.take` | Tomar libros directamente desde el menú | `op` |
| `metaenchants.anvil.color` | Usar colores al renombrar ítems en el yunque | `op` |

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
