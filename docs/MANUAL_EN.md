# Chord (弦) — Complete Manual (Player & Modpack Guide)

Applies to: `Chord v0.5.1` (Minecraft 1.20.1 · Forge 47.3.0+ · Curios API 5.x)

---

## 1. Quick Start (30 Seconds)

1. Open your **Curios** inventory screen and locate the dedicated **Chord** slots (4 slots by default, ordered top-to-bottom `1 → 2 → 3 → 4`).
2. Equip any Chord relics in your desired sequence. Hovering any relic displays a live preview of your active chain and resonance hints.
3. Strike any enemy with melee or ranged attacks (including passive mobs you directly hit and mod target dummies) to trigger the chain in strict order.
4. **Commands**:
   - `/chord give` — Grants all 30 relics + 1 Full-Chord Key (`/chord give <domain>` grants one specific domain).
   - `/chord test` — Previews your current chain 5 blocks ahead.
   - `/chord chain` — Prints your equipped Chord slot sequence.
   - `/chord slots <1~12>` — Expands or shrinks your dedicated Chord slot count.
   - `/chord unlock` — Directly unlocks Full-Chord Overdrive.

---

## 2. Core Mechanics

### 2.1 Sequential Relay & Per-Relic Physical Anchors
- Every relic follows one intuitive rule: manifest at the target/point handed over by the previous slot, then pass its impact or pulse point to the next slot.
- **Decoupled Physical Anchors**: The previous relic determines *where* energy travels, while the next relic chooses its own natural physical origin:
  - **Ground-Erupting** (`Spirit Seed`, `Frost Cluster`, `Starfall` impact): anchors cleanly to solid ground beneath the target's feet.
  - **Body-Centered** (`Refracting Prism`, `Singularity`, `Dandelion Spore`, `Tesla Coil` start): manifests around target body center without vertical drift.
  - **Overhead / Hovering** (`Metronome`, `Hourglass` above target; `Bit Funnel` hovering slightly above and aside).

### 2.2 Cross-Domain Color Inheritance & Same-Domain Resonance
- **Cross-Domain Tint**: Adjacent relics from different domains pass their luminous domain color downstream (e.g., `Starfall ➔ Spirit Seed` grows a starlit golden tree; `Bit Funnel ➔ Spirit Seed` projects a hexagonal cyber healing ring).
- **Same-Domain Resonance**: Adjacent relics of the same domain trigger `+15%` scale and `+20%` damage bonus (configurable) with a resonant star ring.

### 2.3 Spine-Guaranteed Pipeline & Harmonic Proc Scaling (`v0.3.0`)
- Freezes a chain snapshot upon trigger. **Every slot on the main spine is guaranteed to execute**, while extra forks/pulses share a branch budget (`12` normal / `24` overdrive).
- **Harmonic Proc Scaling**: Multi-hit relics (`Tesla Coil`, `Expanding Laser Ring`, `Magma Orb`, `Ink Slash`, `Myriad Swords`) can trigger downstream relics on every hit. Main hits inherit parent proc multiplier (never resetting to `100%`), while secondary branches scale by `parent × 0.45 / √k` (stopping below `0.08`), resize visuals by `√proc`, enforce a 4-tick per-target micro-ICD, and cap per-run healing and crowd control.
- **Dual-Pass Ink & Glow Renderer**: `Xia` (`「侠」`) relics render a distance-sorted translucent black ink pass before the additive luminous gold-edge pass—zero shaders or Mixins.
- **Hourglass Echo** reserves an independent echo budget (`8`) and never schedules nested echoes; when placed in the **final slot**, it automatically echoes the preceding relic instead of idling.
- Per-player fair tick scheduling (`24` due tasks/tick) and client-side same-spot FX coalescing keep TPS and FPS smooth even with 8+ slots.

### 2.4 Unlockable Full-Chord Overdrive
- Right-click the one-time **Full-Chord Key** (`chord:overdrive_key`) to permanently unlock Overdrive (persists across death).
- **Minimal 4-String HUD**: Renders only when Overdrive is unlocked **and** at least 1 Chord relic is equipped; completely hidden otherwise.
- **Cycle**: Each **active player attack** trigger lights 1 string (Metronome auto-triggers and derived Chord damage do not charge). At 4/4 strings, enter **5 seconds of Full-Chord Overdrive**: trigger cooldown drops to `4 ticks`, branch budget doubles, chimes shift up an octave, and the 4 strings vibrate in unison.

---

## 3. Relic & Item Compendium (Complete 30 Relics · 6 Full Domains)

| Domain | Name | Registry ID | One-Sentence Behavior | Notes |
| :--- | :--- | :--- | :--- | :--- |
| **Celestial** | Starfall Pendant | `chord:starfall_pendant` | Calls a tracking meteor onto the impact point | Dual star impact ring on landing |
| **Celestial** | Hourglass | `chord:hourglass` | Replays downstream chain after 1.5s with reverse sands | **In final slot, echoes the previous relic** |
| **Celestial** | Singularity | `chord:singularity` | Gently pulls nearby foes inward, then collapses | Unified pull arbitration; Singularity takes priority |
| **Celestial** | Rift Slash | `chord:dimension_cut` | Freezes space around the target, then shatters it with crossing blades | Crystal sphere charge + 14 crossing slashes |
| **Celestial** | Supernova | `chord:supernova` | Swells a radiant stellar core outward before detonating in starburst rays | Pure outward burst relaying across targets |
| **Life** | Spirit Seed | `chord:spirit_seed` | Grows a translucent 3D luminous spirit tree & heals | Zero block damage; pulses from foliage |
| **Life** | Dandelion Spore | `chord:dandelion_spore` | Drifts translucent spores toward foes & heals lightly | Graceful multi-target spread |
| **Life** | Crimson Blossom | `chord:crimson_blossom` | Piercing crimson lance blooming into dual-layer geometric petal rings | Caster-launched barrage; 1 petal hit/target |
| **Life** | Aurora Vortex | `chord:aurora_vortex` | Unfurls four iridescent ribbons that gently swirl & lash foes | Tangential pull arbitrated with Singularity |
| **Life** | Astral Orbit | `chord:astral_orbit` | Raises a closed orbital ring of four luminous petal cores | Single-scan orbit sweep for area denial |
| **Elemental** | Refracting Prism | `chord:refracting_prism` | Refracts 3 iridescent beams toward nearby foes | Signature 1-to-3 fork catalyst |
| **Elemental** | Frost Cluster | `chord:frost_cluster` | Erupts crystalline ice spikes from underfoot & slows | Passes shatter targets downstream |
| **Elemental** | Magma Orb | `chord:burst_orb` | Lobs a molten crystal orb that splits into bouncing embers | Arc impact + 5 bouncing droplets relaying downstream |
| **Elemental** | Cyclone Disc | `chord:cyclone_disc` | Spinning 8-tooth wind disc ricocheting between enemies | Hop-limited & target-capped Proc Scaling |
| **Elemental** | Cross Beam | `chord:cross_beam` | Fires a broad cross-winged laser piercing a full 14-block line | Skewers lined-up enemies & relays downstream |
| **Mechanical** | Bit Funnel | `chord:bit_funnel` | Deploys a hovering winged funnel that fires 3 lasers | Each laser impact relays downstream |
| **Mechanical** | Metronome | `chord:metronome` | Auto-triggers chain periodically; boosts the next relic | Auto-scans every 3.5s; grants `×1.35` power & `×1.15` scale |
| **Mechanical** | Tesla Coil | `chord:tesla_coil` | Chains up to 4 spiraling arcs across enemies | Primary full relay + secondary Proc Scaling per hop |
| **Mechanical** | Expanding Laser Ring | `chord:expanding_ring` | Launches a widening energy ring that sweeps ahead | 4-stage sweep relaying every hit with micro-ICD |
| **Mechanical** | Crescent Blade | `chord:crescent_blade` | Sweeps a dual-arc hard-edged cyber crescent 13 blocks ahead | High-tech counterpart to Ink Slash |
| **Xia (`「侠」`)** | Ink Slash | `chord:ink_slash` | Sweeps a gold-edged black ink crescent 13 blocks forward | Dual-pass dry-brush ink + tinted luminous edge |
| **Xia (`「侠」`)** | Myriad Swords | `chord:myriad_swords` | Opens an overhead Bagua array raining frost-jade swords | 3 waves of falling blades + ground ripples |
| **Xia (`「侠」`)** | Taiji Array | `chord:taiji_array` | Unfolds a rotating black-and-white Taiji field underfoot | Yin harms & slows foes; Yang heals nearby players |
| **Xia (`「侠」`)** | Seal Talisman | `chord:seal_talisman` | Five ink-written paper talismans ignite in vermilion fire to bind foes | Shared 4s immunity; bosses & `#chord:seal_immune` get short Weakness |
| **Xia (`「侠」`)** | Heavenly Tribulation | `chord:heavenly_tribulation` | Drops a violet-gold thunderbolt and raises a 1.5s Golden Bell guard | 8s independent cooldown, damage reduction, knockback cap & hit ripples |
| **Radiant** | Divine Avatar | `chord:divine_avatar` | Summons a radiant halo-winged avatar that cleaves with your swings | Negative-space shoulder plates & halos in 3rd-person; clear 1st-person |
| **Radiant** | Judgment Sword | `chord:judgment_sword` | Suspends a lone colossal blade aloft before crashing into a radiant cross | High-impact vertical strike + cross shockwave |
| **Radiant** | Holy Pillar | `chord:holy_pillar` | Strikes from the heavens with a towering winged pillar of light | Instant high-impact radiant column |
| **Radiant** | Sky Fracture | `chord:sky_fracture` | Conjures a 5-blade fan over your shoulders that converges on the target | Synchronized converging volley |
| **Radiant** | Ethereal Blades | `chord:ethereal_blades` | Sends floating blades from behind your back in sweeping Bezier arcs | 3 alternating graceful arc slashes leaving prismatic ribbons |
| **Unlock Item** | Full-Chord Key | `chord:overdrive_key` | Right-click once to permanently unlock Full-Chord Overdrive | Not equippable in Chord slots; craftable & chest-lootable |

---

## 4. Modpack Author & Configuration Reference

On first launch, Forge generates two native TOML files in `.minecraft/config/`:

### 4.1 `config/chord-common.toml`
- **`[pipeline]`**: `cooldownTicks` (`24`), `overdriveCooldownTicks` (`4`), `branchBudget` (`12`), `overdriveBranchBudget` (`24`), `echoBudget` (`8`), `maxTasksPerPlayerPerTick` (`24`), `globalDamageMultiplier` (`1.0`), `minBaseDamage` (`4.0`), `maxBaseDamage` (`60.0`), `sameDomainScaleBonus` (`1.15`), `sameDomainDamageBonus` (`1.20`), `repeatHitDecay` (`0.85`), `repeatHitFloor` (`0.50`), `soundVolumeMultiplier` (`1.0`), `allowTargetDummies` (`true`), `procSecondaryFactor` (`0.45`), `procMinThreshold` (`0.08`), `procMaxSecondaryBranches` (`3`), `procTargetCooldownTicks` (`4`), `maxHealPerRun` (`10.0`), `maxControlAppsPerRun` (`8`).
- **`[overdrive]`**: `maxCharge` (`100`), `chargePerActiveHit` (`25`), `durationTicks` (`100`).
- **`[loot]`**: `enableChestLoot` (`true` by default; disables vanilla exploration chest injection when `false`), `chestLootChance` (`0.18`).
- **`[relics.enabled]`**: Independent boolean toggle for each of the 30 relics (`true` by default; disabled relics are smoothly bypassed in the chain).
- **`[relics.tuning]`**: Per-relic damage multipliers, radii, durations, ranges, Golden Bell guard caps, and Seal Talisman immunity timers for all 30 relics.

### 4.2 `config/chord-client.toml`
- **`[visuals]`**: `enableFx` (`true`), `maxActiveFx` (`160`, auto-enables silhouette-preserving compact LOD above 72% load), `enableFxCoalescing` (`true`), `fxOpacityMultiplier` (`1.0`).
- **`[hud]`**: `hudEnabled` (`true`), `hudOffsetX` (`0`), `hudOffsetY` (`0`).

### 4.3 Modpack Tags & Slot Customization
- **Item Tags**: `#chord:relics` and `#chord:domain/{celestial,botanic,elemental,mecha,xia,radiant}` for KubeJS / CraftTweaker / FTB Quests integration.
- **Entity Immunity Tag**: `#chord:seal_immune` (defaults to Ender Dragon, Wither, Warden, Elder Guardian) downgrades Seal Talisman bind to short Weakness.
- Run `/chord slots <1~12>` (or Curios' `/curios set chord <player> <count>`), or override `data/chord/curios/slots/chord.json` (`"size"`) via datapack.

---

## What's New in v1.0.0

- **64 Relics across 7 Domains + 1 Main-Hand Mechanism Weapon**: Adds the **Abyssal** domain, tiered `#blade` flagships (including **Verdant Terra Edge**, **Headless Knight Blade**, **Festive Blade**, **Starfall Wrath**, **Meow Prism**, and **Zenith Chorus**), persistent companion relics (**Master's Yoyo Glove**, **Lunar Chakram**, **Prism Ribbon**), and the standalone main-hand **Star Chain Flail** (`chord:star_chain_flail`).
- **Unified 3D Aim Policy & Spatial Launch Anchors**: Ranged waves follow `FULL_3D` pitch/yaw, melee arcs follow `PITCH_CLAMPED` (±50°), and chained relays inherit accurate three-state `ChainAnchor` origins (`EMITTER_PATH` / `IMPACT_POINT` / `TARGET_SELF`).
- **Proxy Summon & Rope-Physics Flail**:
  - **Prism Ribbon** in slot 1 deploys a persistent soaring aurora ribbon that takes over chain triggering while your melee/flail hits place a top-rendered priority mark (+20% ribbon damage); in back slots it performs a sleek fade-in pierce with damped glide fade-out.
  - **Star Chain Flail** right-clicks to cast/recall with 12-block unilateral rope physics (ground collision, drag step-up, pit-hanging pendulum swing, and taut tension waves), pulsing your entire Chord chain from the spinning flail head.
- **10 Original Watertight Low-Poly `.obj` FX Meshes**: Zero Mixin, zero shader dependency.

## What's New in v1.0.1 — Survival Acquisition Overhaul

- **Modded Exploration Chest Support (`includeModdedChests = true`)**: Automatically injects all 64 relics, the **Star Chain Flail**, and the **Overdrive Key** into vanilla and modded `*:chests/*` loot tables (e.g., YUNG's, When Dungeons Arise, Twilight Forest, Cataclysm), while excluding starter/bonus/village chests. Set `includeModdedChests = false` to restrict injection to the 10 core vanilla exploration chests.
- **Player-Slain Mob & Boss Drops (`enableMobDrops = true`)**:
  - **Hostile Mobs (`Enemy`)**: `0.8%` base chance (`+0.3%` per Looting level) on direct player kills (passive mob grinders and Grave Pact revenants excluded).
  - **Bosses (`#forge:bosses` + Ender Dragon, Wither, Warden, Elder Guardian)**: `75%` base chance (`+5%` per Looting level) on direct player kills.
  - All rates and toggles live under `[loot]` in `config/chord-common.toml`.

---

## Grave Pact Modded Mob & Whitelist / Blacklist Datapack Guide

By default, **Grave Pact (`chord:grave_pact`)** only raises safe vanilla-compatible mobs. To allow modded entities or fine-tune which mobs can be raised in your modpack:

### 1. Enable Modded Mobs in Config
Open `config/chord-common.toml` and set:
```toml
gravePactAllowModMobs = true
```

### 2. Customize Entity Type Tags via Datapack
Create or override these entity type tags in your datapack:
- **Whitelist**: `data/chord/tags/entity_types/revenant_whitelist.json`
- **Blacklist** (takes precedence over both the whitelist and `gravePactAllowModMobs`): `data/chord/tags/entity_types/revenant_blacklist.json`

Example (`revenant_whitelist.json`):
```json
{
  "replace": false,
  "values": [
    { "id": "twilightforest:skeleton_druid", "required": false },
    { "id": "cataclysm:draugr", "required": false }
  ]
}
```
> Always mark optional cross-mod IDs with `"required": false` so the datapack loads cleanly even if a listed mod is absent.
