# BlueMap Player Models

A server-side Forge 1.20.1 add-on for BlueMap 5.12 that adds animated player
models and loaded entities to the map.

## Screenshots

Animated player models, equipment, and vitals:

![Animated player model with equipment and vitals](docs/screenshots/player-model-vitals.png)

Loaded entities rendered alongside players:

![Player model and loaded entities on BlueMap](docs/screenshots/player-model-and-entities.png)

## Features

- Skin-textured 3D player models on interval-synchronized position anchors
- Walk, run, crouch, and mining animations, head pitch, smooth follow, and a
  followed player's look ray
- Extracted vanilla, mod, and configured resource-pack textures and model JSON
- JSON item models for inventory and label icons, including layers, block elements,
  parent inheritance, damage/custom-model-data overrides, and common item tints
- Exact default armor-material textures, overlays, and trims
- Player labels with optional heart and food trackers below the nickname
- Click a player for Inventory, Center, and Follow actions
- Gray offline players at their saved logout positions
- Logout snapshots persisted in the world's `data` folder
- Historical offline players imported from Minecraft's existing `playerdata`
- Up to 128 loaded non-player entities per mapped world, with extracted vanilla
  textures and exact baked 1.20.1 model-layer geometry
- Entities at their last known positions in unloaded chunks, persisted
  across restarts: non-despawning mobs (named, tamed, animals, villagers,
  golems), boats, minecarts, armor stands, and item frames or paintings
- BlueMap-styled, responsive settings and inventory side panels
- Stable inventory slots that do not blink when live data refreshes
- Independent 1-30 second player and entity display-update intervals
- Default-on BETA real-time online-player movement with polling fallback

The add-on reads a deterministic server-visible client-resource stack:
BlueMap's downloaded vanilla client jar, loaded mod resources, then entries in
`config/bluemap/packs` in filename order. The last pack wins. Models, textures,
animation metadata, and atlas definitions are published as SHA-256
content-addressed objects under BlueMap's web root. Atlas aliases and palette
permutations (including armor trims) are resolved during extraction. The
browser caches parsed models, textures, and rendered icons, and selects one
deterministic frame from animated item textures.

Minecraft entity geometry is Java code rather than resource-pack model JSON. The
build therefore bakes Forge's mapped Minecraft 1.20.1 model layers into a compact
browser asset. Vanilla entities with a matching layer use its exact cuboids,
rotations, inflation, omitted faces, and UV layout, posed with their vanilla
renderer's offsets and rotations: mobs, armor stands, every boat, chest boat,
and raft wood type (picked from the boat's published variant), all minecart
variants (without the block inside), leash knots, wither skulls, and shulker
bullets. Slimes and magma cubes (size-dependent), the ender dragon, end
crystals, evoker fangs, tridents, and llama spit (animation- or pitch-driven
renderers) keep the fallback, as do unsupported and modded entities.
State-only renderer layers, `builtin/entity`, Forge custom model loaders, live
compass/clock properties, and other client-only renderers use deterministic
fallbacks because a dedicated server cannot run Minecraft's client renderer.
Mod armor using the normal `ArmorMaterial` texture convention is resolved
exactly; armor supplied only through a client-side custom renderer cannot be.

## Requirements

- Minecraft 1.20.1
- Forge 47.x
- [BlueMap 5.12 Forge 1.20-1.20.4](https://github.com/BlueMap-Minecraft/BlueMap/releases/tag/v5.12)
- Java 21 or newer on the server

Use `bluemap-5.12-mc1.20-6-forge.jar`; the unqualified
`bluemap-5.12-forge.jar` targets newer Minecraft versions.

Newer BlueMap builds for Minecraft 1.20.1 load as well. BlueMap 5.13 changed
its built-in webserver, so the BETA same-port live updates do not register
there and player movement uses fast polling of a small movement feed.

## Install

1. Build with `gradlew.bat build` on Windows or `./gradlew build` elsewhere.
2. Copy `build/libs/bluemap_player_models-1.3.6.jar` into the server's `mods`
   folder beside `bluemap-5.12-mc1.20-6-forge.jar`.
3. Start the server. No client installation or manual webapp edit is needed.

The jar is safe if a modpack synchronizer also copies it to clients: its
BlueMap integration is initialized only on a dedicated server.

The add-on copies and registers versioned JavaScript/CSS through BlueMapAPI.
Players appear after BlueMap has loaded a map. Existing logout positions are
imported from Minecraft's player data when their dimension has a BlueMap map.
Full skins use the signed texture URL already present in each online player's
profile, with BlueMap's configured skin provider as a fallback. Fingerprinted
PNGs are cached through every map's BlueMap asset storage. Skin heads are cut
from the same full skin in the browser, so the label and 3D model stay in sync.

## Configuration

Forge creates `config/bluemap_player_models-common.toml` on first start. Its
`defaults` section contains every Player Models panel toggle and both refresh
intervals. For example, set `playerVitals = true` to show the heart and food
trackers by default, or set any feature to `false` to default it off.

The `movement` section is server-side. `movementRefreshMs` (default 250, 100
to 999) sets how often the small `players-live.json` movement feed is written;
0 or 1000 turns the feed off and the browser then polls `players.json` only.
Restart the server after changing it.

The `entities` section is server-side. `unloadedEntityLimit` (default 256,
0 disables) caps remembered entities in unloaded chunks per world; the least
recently seen are dropped first. They are saved with logout snapshots and
dropped once their chunk loads without them.

Also in `entities`, applied before the 128-per-world live cap and to remembered
entities:

- `excludedTypes` (default empty): entity ids never published, exact or as a
  namespace wildcard, e.g. `["adpother:purified_air", "somemod:*"]`.
- `requireModel` (default `false`): publish only types drawn with a bundled
  model (after aliases); everything else, such as items and modded mobs, is
  hidden instead of shown as a box.
- `modelAliases` (default empty): `"type=model"` or `"type=model;texture"`
  strings that draw a modded type with a bundled model. The texture is the
  explicit one if given, else the type's own `entity/<path>/<path>`, else the
  model's. Malformed entries are skipped with a warning. Examples:
  `"vinery:mule=minecraft:mule"`,
  `"biomesoplenty:boat=minecraft:boat;biomesoplenty:entity/boat/fir"`.

These are defaults, not locks: settings already saved in a visitor's browser
take precedence. Clear that site's browser storage to apply new defaults to an
existing visitor, and restart the server after changing the file.

The `serverLocks` section holds `publishInventories`, `publishHeldItems`, and
`publishArmor` (all `true` by default). Setting one to `false` keeps that data
out of everything the add-on publishes, including logout and imported
`playerdata` snapshots, and removes the matching UI: armor layers and their
toggle, held-item icons, and the inventory panel. With inventories off but held
items or armor on, the player popup offers an "Equipment" panel without the
inventory grid; with all three off there is no panel. Locks are enforced by the
server and cannot be overridden in the browser. Data previously saved for
offline players is not published and is dropped from the saved state on the
next start.

## GeckoLib models

GeckoLib geometry files (`assets/<ns>/geo/**/*.geo.json`) from the same resource
stack are published with the other client resources and listed under `geo` in
the resource manifest. The browser bakes the first `minecraft:geometry` entry
(format 1.12.0 layout: bone pivots, rotations, and parents; cube origin, size,
pivot, rotation, inflate, mirror; box and per-face UV) into a static bind-pose
mesh, following GeckoLib 4's 1.20.1 model factory and renderer. An entity uses
the baked vanilla model if one exists, else a GeckoLib model, else the fallback
box. A geo file that fails to load or parse falls back to the box.

GeckoLib mods choose model and texture in code, so the add-on first tries
`<ns>:geo/<path>.geo.json` and `<ns>:geo/entity/<path>.geo.json` for entity
type `<ns>:<path>`, with the texture `<ns>:textures/entity/<path>.png` or the
conventional entity texture. Other layouts need an entry in the `geckolib`
section's `geoModels` list:

```toml
[geckolib]
geoModels = ["examplemod:beast=examplemod:geo/mobs/beast.geo.json,examplemod:textures/mobs/beast.png"]
```

The texture part is optional; malformed entries are skipped with one warning.
Configured entries override built-in mappings, which cover Untitled Duck Mod's
`untitledduckmod:duck` and `untitledduckmod:goose` while that mod is loaded.

Limits: no animations, no per-entity variants (one texture per entity type,
e.g. the default mallard and goose, not females, breeds, or ducklings), no baby
scaling, and no GeckoLib render layers or custom bone renderers.

## BlueMap3D integration

With [Create](https://modrinth.com/mod/create) and BlueMap3D installed, entities
and players physically tied to a Create contraption move with BlueMap3D's mesh
instead of drifting against it: the minecart under a minecart contraption, and
anything seated on a contraption or a train carriage. Neither mod is a
dependency; Create is read through reflection and the browser feature-detects
BlueMap3D's `window.__bluemap3d` lookup.

On each refresh the server adds an `attachment` to such an entity or online
player: the BlueMap3D object id (`create_contraptions/<dim ns>/<dim path>/<uuid>`,
or `.../<train uuid>/<carriage index>` for carriages), the entity's offset from
the object's pivot in the object's local frame, and its yaw relative to the
object. The browser then places the actor on the object as BlueMap3D draws it
in that frame, blending over a quarter second when it attaches or detaches. If
the object is not drawn (BlueMap3D missing, mesh still loading, another map),
the actor keeps its normal smoothed movement. Remembered entities in unloaded
chunks keep their last attachment, matching BlueMap3D's frozen contraptions.

Set `publishAttachments = false` in the `bluemap3d` section to turn it off. If
Create's contraption members cannot be read, attachments are disabled for the
session with one debug log line. Only yaw follows the object: pitch and roll of
a tilted or rotating contraption move the attached actor's position but do not
tilt its model, and the yaw is undefined for a contraption whose forward axis
points straight up or down.

## BETA same-port live updates

Real-time movement is enabled by default. Turn off the `BETA` switch in the
Player Models settings to disable it; normal JSON polling remains active for
metadata and automatic fallback.

The add-on registers `/bluemap-player-models/live` directly on BlueMap 5.12's
built-in webserver. It automatically uses the same origin and port as the map,
including `https://map.example.com/`. No second public port or
reverse proxy is needed.

BlueMap 5.12 does not expose raw connections for a WebSocket upgrade, so this
mode uses one long-lived HTTP request that completes on the next movement
snapshot and is immediately renewed. Movement still arrives in real time
without interval polling. The route uses BlueMap 5.12's implementation API,
which is why the required BlueMap version is pinned above.

The live route exposes the same visible player coordinates as the map. If HTTP
access control is added later, it must cover `/bluemap-player-models/live` too.
Live traffic is excluded from BlueMap's activity log to avoid high-volume access
logs; ordinary BlueMap requests are unchanged.

### Fast polling fallback

When BETA live updates are off or unavailable (BlueMap 5.13+), browsers poll
`players-live.json` next to `players.json` at `movementRefreshMs`. It holds only
online-player position, rotation, pose, and vitals, with a timestamp so stale
responses are dropped. The server writes it per map, only while the players'
movement data changed, and skips a write while the previous one is still
running. Entities and inventories stay on the regular `players.json` refresh.
The panel shows "Connected - fast polling" while it is active. Polling pauses in
hidden tabs and backs off after errors. Expect about 4 small requests per second
per viewer at the default (one per second on an idle map), roughly 250 bytes
per online player each.

A reverse proxy or CDN must not cache `players-live.json`; the browser sends
`Cache-Control: no-store`, and the feed exposes the same coordinates as the map.

## Privacy

Complete inventories, held items, armor, and online health/hunger values are
included in the map's JSON asset so the browser can render them; they are not
access-controlled separately from BlueMap. Use `serverLocks` to withhold items. Do not deploy this add-on on a public map unless
publishing this player data is intentional.

The extracted vanilla, mod, and configured-pack client assets are also
published beneath the public BlueMap web root. Do not put private material in a
server resource pack used by this add-on.

## Checks

```text
gradlew.bat build
node src/test/js/player-models.test.cjs
```
