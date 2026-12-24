---
name: create-real-trains
description: >-
  Use this skill when developing, modifying, refactoring, testing, or releasing
  Create: Real Trains (mod ID create_real_trains, NeoForge 1.21.1 / Create 6.0.10+),
  including rolling stock (E235, Seibu 2071), traction, mascon, ATOS/announcements,
  train LCDs, display boards, rail dispatch, catenary power, compatibility aliases,
  or documentation.
---

# Create: Real Trains Development Skill

Create: Real Trains (CRT) is a single unified NeoForge 1.21.1 Mod (`create_real_trains`) combining the former CTCS (`net.createtraincontrol`) and Create Real Train (`net.createrealtrain`) codebases.

- **Required dependencies**: Create 6.0.10+, Create: Electro Energetics (CEE) 1.21.1-1.1.4+.
- **Optional dependencies**: Create Railways Navigator + DragonLib, Create Diesel Generators (CDG), Steam 'n' Rails (monorail), Sable, FramedBlocks, Copycats+.
- **Completely removed (do not reintroduce)**: Create: Media Systems (CMS / `org.haruyq.createmediasystems.*`), Create: Frontier Science (CFS), Create: Refinery 'n' Reactors (RnR).

## References (read on demand)

- Detailed architecture, invariants, versioning, and subsystem rules: [conventions.md](./references/conventions.md)
- Design policy, Create/CEE alignment, GUI exceptions, visual and audio rules: [design.md](./references/design.md)
- Release history and migration context: [changelog.md](./references/changelog.md)
- Functional specifications in the repository: `docs/README.md`

## Core Workflow

1. Read the relevant section of `references/conventions.md`, `references/design.md`, and `docs/`.
2. Respect compatibility boundaries:
   - Keep `LegacyIds` aliases for `create_train_controlling_systems:*`, `createrealtrain:*`, and CFS legacy IDs.
   - Keep legacy `SavedData` names and config filenames intact.
   - Ignore legacy `E235MediaSource` tags on existing vehicle NBT without crashing.
   - Do not add cross-mod mixins between `net.createrealtrain` and `net.createtraincontrol`; call Java APIs directly.
   - Do not reintroduce CMS/CFS/RnR JARs, imports, or recipe ingredients.
3. For display/rendering changes (HUD, LCD, blocks, entities, Ponder, JEI), update corresponding screenshots per `docs/screenshots.md`.
4. Keep `tools/lang.py` synchronized when editing CTCS language keys (do not forget merged CRT keys in `en_us.json` / `ja_jp.json`).

## Verification Commands

```bash
./gradlew build
./gradlew test
./gradlew runGameTestServer                            # All optional mods present
./gradlew runGameTestServer -Pstandalone               # Create + CEE only
./gradlew runGameTestServer -Pstandalone -PwithNavigator
python3 tools/lang.py
npm ci && npm test && npm run build:mod                # When changing web/ LCD screens
./gradlew vvvfAudioCheck                               # When changing VVVF synthesis
```

For headless client startup checks in Linux without a GPU:

```bash
LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a ./gradlew runClient --no-daemon
```
