# AAEngine

[AAItems integration and shared YAML guide](docs/aaitems.md)

AAEngine is a clean-room Paper/Folia custom-content engine specification and implementation workspace.

Implemented so far:

- custom items (definitions, transactional reload, `/aaengine give`)
- resource-pack compilation and publishing

The other content areas described in the specification (blocks, furniture, mechanics, recipes, fonts, integrations) are not implemented yet.

Start with [`SPECIFICATION.md`](./SPECIFICATION.md).

## Clean-room rule

This repository is intended for an independent implementation based on public sources: the Minecraft resource pack format and data components, the Paper API, the public documentation of existing plugins, and runtime tests on a Paper server. Do not commit copied or decompiled proprietary source code, or anything taken from the inside of a third-party binary. See section 62 of the specification.

## Build

Requirements: JDK 25 (Temurin). Gradle is provided by the wrapper.

```bash
./gradlew build
```

The Paper plugin jar is produced in `engine-paper/build/libs/`.

Modules:

- engine-api
- engine-core
- engine-paper
- engine-items
- engine-pack

See [`CONTRIBUTING.md`](./CONTRIBUTING.md) for the module layout, lockfile policy and commit conventions.

See also [docs/compatibility.md](./docs/compatibility.md) for how AAEngine approaches compatibility with other plugins (API, planned configuration converter, integrations), [docs/items.md](./docs/items.md) for the item file format, reload and commands, and [docs/pack.md](./docs/pack.md) for the resource pack pipeline (Minecraft 26.2, pack format 88).

## Resource pack (phase 3)

Put textures and models in `plugins/AAEngine/pack/assets/`, third-party packs in `plugins/AAEngine/pack/external/*.zip`, then reference them from item files:

```yaml
items:
  ruby_sword:
    item: { material: DIAMOND_SWORD, name: "<red>Ruby Sword" }
    model: { texture: aaengine:item/ruby_sword }
```

`/aaengine pack build` writes a deterministic `cache/pack/aaengine-pack.zip` (SHA-1 and SHA-256 reported, incremental cache), `/aaengine validate` checks every reference without writing. With `pack.distribution: external`, upload the zip to your HTTPS URL, run `/aaengine pack publish`, and AAEngine sends that URL and the published SHA-1 to players on join (a build alone never changes what players receive).

---

Developped by AzurHOSTS.com and powered by AzurWare.fr.
