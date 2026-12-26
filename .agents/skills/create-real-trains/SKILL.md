---
name: create-real-trains
description: >-
  Use this skill when developing, modifying, refactoring, testing, or releasing
  Create: Real Trains (mod ID create_real_trains, NeoForge 1.21.1 / Create 6.0.10+),
  including rolling stock (E235, Seibu 2071, E5 Shinkansen), traction, mascon, ATOS/announcements,
  train LCDs, display boards, rail dispatch, catenary power, compatibility aliases,
  or documentation.
---

# Create: Real Trains Development Skill

Create: Real Trains (CRT) is a single unified NeoForge 1.21.1 Mod (`create_real_trains`) combining the former CTCS (`net.createtraincontrol`) and Create Real Train (`net.createrealtrain`) codebases.

- **Required dependency**: Create 6.0.10+. CRT supplies its own traction grid and accepts NeoForge FE or Create rotational power.
- **Optional dependencies**: Create Diesel Generators (CDG), Steam 'n' Rails (monorail), Sable, FramedBlocks, Copycats+, and client-only Veil lighting.
- **Completely removed (do not reintroduce)**: Create: Electro Energetics (CEE), Create: Media Systems (CMS), Create: Frontier Science (CFS), Create: Refinery 'n' Reactors (RnR).

## References (read on demand)

- Detailed architecture, invariants, versioning, and subsystem rules: [conventions.md](./references/conventions.md)
- Design policy, Create and native rail power integration, GUI exceptions, visual and audio rules: [design.md](./references/design.md)
- Release history and migration context: [changelog.md](./references/changelog.md)
- [E5 train and traction](../../../docs/e5.md), [U4 body](../../../docs/e5-exterior.md), [seats, instruments and coupling](../../../docs/e5-interior.md)
- Functional specifications in the repository: `docs/README.md`

## Core Workflow

1. Read the relevant section of `references/conventions.md`, `references/design.md`, and `docs/`.
2. Respect compatibility boundaries:
   - Keep `LegacyIds` aliases for `create_train_controlling_systems:*`, `createrealtrain:*`, and CFS legacy IDs.
   - Keep legacy `SavedData` names and config filenames intact.
   - Ignore legacy `E235MediaSource` tags on existing vehicle NBT without crashing.
   - Do not add cross-mod mixins between `net.createrealtrain` and `net.createtraincontrol`; call Java APIs directly.
   - Do not reintroduce CEE/CMS/CFS/RnR JARs, imports, or recipe ingredients.
3. For display/rendering changes (HUD, LCD, blocks, entities, Ponder, JEI), update corresponding screenshots per `docs/screenshots.md`.
4. Keep `tools/lang.py` synchronized when editing CTCS language keys (do not forget merged CRT keys in `en_us.json` / `ja_jp.json`).

## Timetable and dispatch

- Run dispatch, station boards, passenger routing and announcements with Create alone. Use the shared Timetable snapshot and station index. Leave the former Navigator and DragonLib out of runtime and build dependencies.
- Keep selector indices stable across service changes, loops, technical stops and platform reassignments. Preserve old UUIDs on import. Verify scheduled holds against the game tick clock and do not bypass signal or traction limits.

## Traction, equipment and migration

- Follow [the electrical and equipment checks](./references/electrification.md) when changing wire geometry, power, signs, Ponder or rolling stock behaviour. Check the E5 supply separately from the E235 and Seibu 2071 supplies. Use the same geometry and voltage for the client, contact arc and server checks.
- Prioritize realism for vehicle models, infrastructure, animation, light and sound. Study actual photographs, drawings, recorded motion and audio, including close-ups and operating states. Use dedicated geometry, time-dependent light, trails and local audio for electrical and vehicle effects. Do not substitute stock Minecraft particle sprites. Keep the interface Minecraft-like.
- Ground physical equipment in real photographs. Keep settings screens consistent with Minecraft and Create. Record source links and label gameplay approximations.
- Include survival recipes, tags, drops, a relevant Ponder entry and bilingual instructions for new equipment. Check the Create-only path separately from optional integrations.
- Use isolated copies for world migration and performance comparisons. Record formation count, speeds, warm-up, camera, render settings and tick and frame timings. Preserve the source save.

## Verification Commands

```bash
./gradlew build
./gradlew test
./gradlew runGameTestServer                            # All optional mods present
./gradlew runGameTestServer -Pstandalone               # Create only
python3 tools/lang.py
npm ci && npm test && npm run build:mod                # When changing web/ LCD screens
./gradlew vvvfAudioCheck                               # When changing VVVF synthesis
```

For headless client startup checks in Linux without a GPU:

```bash
LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a ./gradlew runClient --no-daemon
```
