<p align="center">
  <img src="src/main/resources/chord_logo.png" alt="Chord Logo" width="160" />
</p>

# 弦 · Chord

[![Minecraft](https://img.shields.io/badge/Minecraft-1.20.1-62B47A?style=flat-square)](#)
[![Forge](https://img.shields.io/badge/Forge-47.3.0+-F16436?style=flat-square)](#)
[![Curios](https://img.shields.io/badge/Requires-Curios%20API-6C8EEF?style=flat-square)](#)
[![License](https://img.shields.io/badge/License-MIT-blue?style=flat-square)](LICENSE)

> **Order matters. Visuals are the build.**
> **顺序即构筑，视觉即机制。**

**弦 (Chord)** is a lightweight, zero-Mixin sequential visual synergy relic mod for **Minecraft 1.20.1 (Forge + Curios)**.
Instead of bloated stat sticks, every relic holds **one single intuitive visual effect**—equip them in your ordered **Chord slots**, and watch each relic hand its impact point and domain color down the chain:

- **`★ Starfall Pendant ➔ ✿ Spirit Seed`** — A meteor strikes the ground, and a luminous starlit spirit tree sprouts right from the crater.
- **`墨 Ink Slash ➔ ✕ Rift Slash`** — A sweeping gold-rimmed black ink arc slices through foes, freezing space at every strike before shattering it in crossing blades.
- **`☀ Divine Avatar ➔ 剑 Myriad Swords`** — A radiant halo-winged avatar manifests behind you to cleave in sync with your swings, raining frost-jade swords from an overhead Bagua array.
- **`⚡ Tesla Coil ➔ ❄ Frost Cluster`** — Chain lightning jumps across enemies, and crystalline ice spikes erupt beneath **every** shocked foe with harmonic Proc Scaling.

---

## Documentation / 操作手册

- **中文完整操作手册（玩家图鉴 + 整合包作者调参指南）**：[docs/MANUAL_ZH.md](docs/MANUAL_ZH.md)
- **Full English Manual (Player Guide & Modpack Configuration)**：[docs/MANUAL_EN.md](docs/MANUAL_EN.md)

---

## Key Features / 核心特性

- **Sequential Pipeline (`1 → 2 → 3 → ...`)**: Equip relics in dedicated Curios **Chord** slots (4 by default, expandable `1–12` via `/chord slots <n>` or Curios datapacks).
- **Per-Relic Physical Anchors**: Ground-erupting, body-centered, and overhead relics each manifest at their own natural physical anchor without drifting.
- **Cross-Domain Color Inheritance & Same-Domain Resonance**: Downstream 3D effects inherit the luminous palette of the preceding domain; adjacent same-domain relics trigger `+15%` scale & `+20%` power resonance.
- **Dual-Pass Ink & Glow 3D Renderer (`v0.3.0+`)**: Combines a distance-sorted translucent ink pass (black brush dry-strokes, Taiji yin-yang disks, burning paper talismans & storm clouds) with an additive luminous edge pass—zero shaders or Mixins required.
- **Harmonic Proc Scaling**: Multi-hit relics trigger downstream effects on **every** hit with clean secondary scaling (`parent × 0.45 / √k`), visual `√proc` sizing, per-target micro-ICD, and heal/CC run caps.
- **64 Relics across 7 Full Domains + 1 Main-Hand Mechanism Weapon (`v1.0.0`)**: Covers **Celestial**, **Life**, **Elemental**, **Mechanical**, **Xia (`「侠」`)**, **Radiant (`辉光系`)**, and **Abyssal (`深渊系`)**, featuring tiered `#blade` progressions (up to Verdant Terra Edge & Zenith Chorus drawing random swords from `#minecraft:swords` + `#chord:zenith_swords`), persistent companion relics (Master's Yoyo Glove, Lunar Chakram, Prism Ribbon with Proxy Summon & priority marking), and the standalone main-hand **Star Chain Flail** (`chord:star_chain_flail`) with 12-block unilateral rope physics.
- **3D Aim Policy, Spatial Launch Anchors & Custom Low-Poly 3D Meshes (`v0.9.0–v1.0.0`)**: Unified `FULL_3D` / `PITCH_CLAMPED` / `GROUND_HORIZONTAL` aim basis, three-state `ChainAnchor` (`EMITTER_PATH` / `IMPACT_POINT` / `TARGET_SELF`), `10` original watertight low-poly `.obj` FX meshes, and lightweight persistent companion snapshots (`S2CChordCompanionSnapshotPacket`, protocol `2.6.0`).
- **High-Load Silhouette-Preserving LOD (`v0.5.0`)**: Automatically trims secondary sparks and trail segments when active FX approach the client budget while preserving every attack silhouette and landing telegraph.
- **Unified Pull Arbitration (`v0.5.0`)**: Singularity radial wells and Aurora Vortex tangential ribbons arbitrate per entity per tick (Singularity priority, velocity-capped, boss/`#chord:seal_immune` safe).
- **Modpack-Ready Ecosystem**: Domain item tags (`#chord:relics`, `#chord:domain/*`), boss immunity tag (`#chord:seal_immune`), domain-sorted creative tab, `/chord give <domain>`, and toggleable exploration & modded chest loot + player-slain mob/boss drops (`[loot]`).
- **Unlockable Full-Chord Overdrive**: Right-click the one-time **Full-Chord Key** (`chord:overdrive_key`) to permanently unlock a minimal 4-string HUD (hidden whenever no Chord relic is equipped). Four active attack triggers unleash 5 seconds of rapid-fire overdrive with doubled branch budget and octave-shifted chimes.
- **100% Configurable for Modpacks**: Native Forge `config/chord-common.toml` and `config/chord-client.toml` expose cooldowns, budgets, multipliers, per-relic toggles, singularity pull caps, FX caps, and HUD offsets.

---

## Installation & Quick Start / 安装与速通

1. Install **Minecraft 1.20.1**, **Forge 47.3.0+**, and **Curios API (5.x)**.
2. Drop `chord-1.0.1.jar` into your `mods/` folder.
3. In-game quick try (or craft all items in survival / loot them from vanilla & modded exploration chests / slay hostile mobs & `#forge:bosses` bosses):
   - `/chord give` — Grants all 64 relics + 1 Full-Chord Key (`/chord give abyssal`, `/chord give xia`, or `/chord give radiant` grants one specific domain).
   - `/chord slots 6` — Adjusts your Chord slot count (`1–12`).
   - `/chord test` — Previews your equipped chain 5 blocks ahead.

## Building from Source / 从源码构建

Requires **JDK 17**:

```powershell
$env:JAVA_HOME = "<path-to-jdk-17>"
.\gradlew.bat build
```

Built jar output: `build/libs/chord-<version>.jar`.

## License & Original Assets

Released under the [MIT License](LICENSE).

All code, 3D low-poly meshes (`.obj`), and pixel textures bundled in **弦 · Chord** are 100% original creations. Certain combat mechanics and visual motifs pay homage to classic action and sandbox games; this project is an independent open-source mod and is not affiliated with or endorsed by Re-Logic or any other third-party rights holders.
