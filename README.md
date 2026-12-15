# Elemental Chains (v1.2 - Soul Items & Tier II Evolution)

Paper plugin + resource pack. Each player binds their soul to **one** elemental chain (permanently, until a
**Chain Remove**), can **evolve** it to **Tier II** with an **Evolve Soul**, or get a random one from a **Book of Chain**.
Tier II keeps *every* Tier I ability and adds a passive + a right-click ability.

> Requirements: Paper 1.21.4+ (built against `paper-api 1.21.4`), Java 21, client 1.21.4+.
> The **Nimbus** needs a **1.21.6+** server (it rides a Happy Ghast). Not for Spigot.

## Chains
| Chain | Tier I (F with an EMPTY offhand + passives) | Tier II (adds) - right-click with an EMPTY offhand |
|---|---|---|
| **Lightning** | Streak: every 5 consecutive melee hits on one target -> bolt (4 HP). F: lightning projectile, 6 HP + Paralyzed 3 s (65 s) | **Lightning Speed** (Speed II). **Lightning Dash**: ~8 blocks along your look direction, never through blocks, never into danger (20 s) |
| **Fire** | Fire Resistance. F: Healing Fire Circle + Magma Cube core, heals only you, 30 s (60 s) | **Basalt Walker**: lava under you turns to basalt, restored later. **Fireball**: right-click to summon above your head, right-click again to launch; 7 HP, creeper-size explosion, no block damage (120 s, starts on launch) |
| **Water** | Water Breathing. F: shark bites nearest enemy once, 6 HP + Bleeding (60 s) | **Dolphin's Grace I**. **Shark Bite**: a giant mouth rises under your **last-hit target** (<=10 blocks): 7 HP, Slowness II 6 s, you heal 3 HP (30 s*) |
| **Air** | Double jump. F: wind push + Slowness 3 s (60 s) | **Triple Jump** (stronger 3rd jump). **Nimbus Cloud**: rideable cloud, 2x Happy-Ghast speed, only you steer, gone 10 s after you leave it, touching enemies get Levitation + Nausea 5 s (45 s) |
| **Earth** | Haste I. F: tremor, stun 3 s + screen shake (65 s) | **Last Stand**: Resistance I below 3.5 hearts. **Earth Drill**: hold right-click to charge 1-3 s (1-3 hearts), release to fire (30 s*) |

\* *Cooldowns for Shark Bite and Earth Drill were not specified - 30 s each, change them in `config.yml`.*

Bleeding (8 s, 6 HP total): blocks **all** healing (regen, golden apples, potions, stew, other plugins), removes and prevents Regeneration.

### Using right-click abilities (important)
Minecraft never sends an empty-hand right-click in the **air** to the server, so Tier II abilities need an item in your
**main hand** - hold your **soulbound chain** (it is always in your inventory). Items with their own right-click use (food, bows, blocks...) are never hijacked.
Earth Drill detects "hold" and "release" from the client's repeated right-click packets (about every 4 ticks); a short gap
(`release-grace-ticks`, default 7) counts as release. No packet library is required.

## Special items (all identified by hidden plugin tags with a unique id, never by name; each id is burned when used)
| Item | Does |
|---|---|
| **Chain Remove** (`§cChain Remove`) | Needs a bound chain. Right-click -> confirm menu (shows your chain). Confirm consumes exactly one and removes the binding (and Tier). Cancel/no chain -> nothing consumed. |
| **Evolve Soul** | Needs a bound **Tier I** chain. Right-click -> confirm menu showing current vs Tier II look + new abilities. Consumes one, upgrades the same element, plays the evolution animation (orbiting chains, particles, explosion, sound, title *SOUL EVOLVED! / TIER II UNLOCKED*). Not usable at Tier II. |
| **Book of Chain** | Needs **no** bound chain. Right-click -> opening animation and roulette; every enabled chain has an equal chance (20% with five); the winner is bound automatically (Tier I). Binding + consumption happen at once, so closing the GUI can't lose it. |

Admin: `/chains give <player> remover|evolve|book`.

## Soul binding (unchanged rules)
One chain per player, saved by UUID, survives death/relog. The soulbound chain item cannot be dropped, moved, swapped, put in containers,
or picked up by anyone else; it is re-issued if missing (and replaced by the Tier II model on evolution). `/soul` shows: chain, tier, Tier I abilities,
Tier II abilities (locked/unlocked), binding date, evolution status, Tier II glow.

## Cooldown HUD
Icons for the abilities you have (Tier I + Tier II; Air also shows jumps left) with the remaining seconds on a darkened icon; restores when ready; updates live;
refreshes on bind / evolve. `/chains hud [on|off]`, config section `hud`.

**Technical limit (not hidden):** a vanilla resource pack cannot place arbitrary HUD elements. This is the closest vanilla-compatible version: custom font
glyphs drawn through the **action bar**, shifted left of the hotbar with negative-width space glyphs. It is *near* the bottom-left but not pixel-exact, and plugin
messages replace it for ~2 s. Exact bottom-left placement would need a client mod - **none is included**. Fine-tune with `hud.offset-px` (horizontal) and
`HUD_ASCENT_ICON` / `HUD_ASCENT_DIGIT` in `tools/pack_v2.py` (vertical), then regenerate the pack.

## Build
```
./build.sh          # or:  mvn clean package        (JDK 21 + Maven + internet for the Paper API)
```
JAR: `target/ElementalChains-1.0.0.jar`. No JDK? use the GitHub Actions workflow from the previous README (kept below).
`python3 tools/generate_resourcepack.py` (Pillow) regenerates every texture/model/font and `dist/ElementalChains-ResourcePack.zip`.

```yaml
name: build
on: [push, workflow_dispatch]
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: '21' }
      - run: mvn -B clean package
      - uses: actions/upload-artifact@v4
        with: { name: ElementalChains, path: target/*.jar }
```

## Install / update
1. Replace the old JAR in `plugins/`. **Delete the old `config.yml`** so the new one is generated (`data.yml` is kept; existing bindings carry over as Tier I).
2. Resource pack: `ElementalChains-ResourcePack.zip` -> `.minecraft/resourcepacks`, or host it and set `resource-pack.*` in `config.yml`. **The HUD, Tier II models and special items need the pack**; without it items look like Lead/Echo Shard/Nether Star/Book and the HUD shows garbage glyphs (set `hud.enabled: false` for pack-less servers).
3. `/chains reload` applies config changes.

## Commands
`/chains` (GUI, click twice to bind), `/soul`, `/chains info`, `/chains equip <element>`, `/chains hud [on|off]`;
admin: `/chains give <player> <element|remover|evolve|book>`, `/chains remove [player]`, `/chains tier <player> <1|2>`, `/chains reload`.

## Resource pack contents
Tier I chains (unchanged) + Tier II chains (`*_chain_t2`: 5 links, per-element ornaments, **animated pulsing glow** textures), `chain_remove`, `evolve_soul` (animated),
`book_of_chain`, ability models `shark_mouth_open/closed`, `fireball` (animated), `nimbus` (animated), `earth_drill`, `lightning_streak` (animated), `fire_core`, `shark`,
and the HUD font `assets/elementalchains/font/hud.json` with 11 ability icons (ready + darkened) and digits. Vanilla item models cannot be truly emissive; "glow" = animated
bright textures + enchant glint + particles.

## Known limitations / things to test
- **Nimbus** relies on Happy Ghast riding mechanics (1.21.6+); speed is the ghast's flying-speed attribute x `speed-multiplier`. Tune on your server.
- Display-entity orientation (shark, drill) depends on the client's item-display flip: if reversed, set `chains.water.shark.model-yaw-offset-degrees` / `chains.earth.tier2.drill.model-flip`.
- Creative-mode players bypass inventory restrictions (vanilla).
- Basalt Walker keeps its undo list in `basalt.yml` so lava is restored even after a crash.
- Set `settings.debug: true` for extra logging.
