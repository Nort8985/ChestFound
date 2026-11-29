# ChestSearch

A **client-side** search engine for your Minecraft containers. ChestSearch remembers what you put
in every chest, barrel and shulker box you open, and finds the item again in a second — even after
you forgot which of the two hundred chests it was in.

* Minecraft **1.21.11** · Fabric Loader ≥ 0.18.0 · Fabric API · Java 21
* No server-side installation, no server commands, no packet tricks — everything is derived from
  data the client already has.
* Not an X-ray mod: only containers **you have opened yourself** are ever indexed, and markers are
  only drawn for chunks the client has actually loaded.

[Русская версия](README.md)

---

## 1. Installing

1. Install [Fabric Loader](https://fabricmc.net/use/) 0.18.0 or newer for Minecraft 1.21.11.
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) for 1.21.11 into your `mods` folder.
3. Put `chestsearch-1.0.3.jar` (the current version) into the same `mods` folder.
4. Launch the game. The mod is client-only; servers do not need it and cannot detect it as a
   server-side requirement.

### Building from source

```bash
./gradlew build          # jar in build/libs/chestsearch-1.0.3.jar
./gradlew test           # unit tests for the database and the search engine
```

The build is configuration-cache clean and runs on JDK 21. CI (`.github/workflows/build.yml`)
compiles both source sets, runs the tests and packages the jar on every push.

---

## 2. Using it

### Indexing containers

Just play. Whenever you open a chest, a double chest, a barrel or a shulker box, its contents are
recorded after a short debounce. Re-opening the same container updates the existing record instead
of creating a second one, and a double chest is stored as **one** entry that knows both halves.

The player inventory part of a container screen is never read, so your carried items never end up
in the index.

### Opening the search window

| Action | Default key |
| --- | --- |
| Open the search window | `C` |
| Open the storage list | `[` |
| Show/hide all markers | `]` |
| Clear all markers | `\` |

All four are rebindable in *Options → Controls → Key Binds* under the **ChestSearch** category.
The search and storage windows can also be opened from the small **CS** button that appears next to
the title of the player inventory and of every container window.

Closing the search window returns you to the container you came from, so you can keep playing
without re-opening anything.

### The search window

* **Search field** — matches English names, Russian (or any game language) names, Minecraft ids and
  partial words. `diamond`, `minecraft:diamond`, `алмаз` and `алм` all find the same item; multiple
  words narrow the result (`diamond block`, `алмаз блок`). Modded items work as long as the item is
  registered and has a name.
* **Filter chips** — all / chests / barrels / shulkers / only loaded / sort mode.
* **Result rows** — item icon and count, localized name, item id, storage coordinates, dimension and
  a freshness/availability status (`loaded`, `unloaded`, ageing).
* **Totals** — item count, number of storages and the search time are shown under the list.
* **Row actions** — left click opens the storage details, right click (or a click in the rightmost
  column) toggles a marker for that storage.
* Windows adapt to the GUI scale and to any resolution; the size is remembered between sessions.

### Storage list

A separate window with *every* storage of the current world: filter by type, filter by coordinates
or numbers, sort by distance / type / coordinates / last scan / item count, see chunk load state and
open the contents. Entries are never deleted because their chunk is unloaded — the list tells you
that the data cannot be verified right now.

### Details view

Full item list of one storage (icon, name, id, count), coordinates of both halves for double
chests, dimension, last scan time and a delete/rescan/marker action. Click an item to search for it.

### Markers (waypoints)

Selected storages get a marker above them, centred between the halves of a double chest. Markers
show the direction and distance in the HUD strip above the hotbar and on the marker label.

The strip arrow is screen-relative: it points up when the chest is straight ahead, right when it is
to your right, and down when it is behind you. The conversion from world coordinates and your yaw
lives in `navigation.DirectionHelper` and is covered by unit tests (see below), because a sign error
there silently mirrors the arrow left/right, which is hard to notice and easy to get wrong.

Markers are only drawn for the current dimension and only for chunks that are currently loaded;
they never modify the world.

---

## 3. Where the data lives

```
config/chestsearch/config.json            settings
config/chestsearch/worlds/<world>/storage.json   one database per world / server
config/chestsearch/worlds/<world>/backups/       rolling backups (5 kept)
config/chestsearch/exports/                      export files
```

The world folder derives from the connection identity, so singleplayer saves and different servers
never share a database:

| Situation | World key | Folder |
| --- | --- | --- |
| Singleplayer | `sp:<full save folder path>` | `worlds/sp_<sanitised path>_<hash>/` |
| Multiplayer | `mp:<host:port>` | `worlds/mp_<host>_<hash>/` |
| Unknown | `fb:<name>` | `worlds/fb_<name>_<hash>/` |

The singleplayer key is the **save folder** (`<.minecraft>/saves/<folder>`), not the world name:

* renaming a world in the save list does not change its folder, so the index stays;
* two worlds with the same name get separate databases, because their folders differ;
* moving the world folder by hand produces a new key — the client has no other stable handle.

Before 1.0.2 the key was the world name. Such an old database is moved to the new folder automatically
on the first join (the log line is `Migrated the database of '<world>'`). The JSON file stores a format
version, the world key and per storage: id, type, block id, coordinates, second half, dimension,
slot count, item id → count map, first seen and last scan timestamps, scan count.

Saving is atomic: write `.tmp` → rotate the previous file into `backups/` → `ATOMIC_MOVE`. A corrupt
file is moved aside as `storage.json.corrupt-<timestamp>.json` and the mod starts with an empty
database instead of crashing. All disk I/O happens on a single daemon thread; nothing touches the
world off the client thread.

### Settings (`config.json` and the in-game settings window)

| Setting | Default | Meaning |
| --- | --- | --- |
| `scanEnabled` | `true` | master switch for automatic scanning |
| `autoSave` / `autoSaveDelaySeconds` | `true` / `8` | debounced automatic saving |
| `waypointsEnabled` | `true` | draw markers in the world |
| `waypointMaxDistance` | `256` | max marker distance in blocks (0 = unlimited) |
| `waypointLabels` | `true` | draw name/distance labels on markers |
| `showInventoryButton` | `true` | show the **CS** button in the inventory/containers |
| `rememberWindowSize` | `true` | remember the search window size |
| `defaultSortMode` | `count` | initial sort mode |
| `disabledTypes` | `[]` | storage types that should never be indexed |

The settings window also offers **Export / Import / Clear database**. Export writes a JSON file to
`config/chestsearch/exports/`; Import reads the newest export and merges it, skipping duplicate ids;
Clear empties the current world's database after a confirmation.

---

## 4. Architecture

```
com.nort8985.chestsearch
├── client        entrypoint, DI, lifecycle wiring, keybinds, HUD strip
├── scanner       container detection, double-chest pairing, slot reading
├── database      JSON serializer, in-memory index, async manager (atomic saves)
├── data          StorageType, ChestData, BlockPosData, ItemData, WorldIdentifier
├── search         query parsing, name resolution, filtering, ranking, response cache
├── gui           window base, main search, storage list, details, settings, widgets
├── navigation    waypoints, HUD/3D marker rendering
├── config        settings bean and its manager
├── mixin         one hook: maintain the "CS" button in handled screens
└── util          chunk helpers, item-name provider, query context
```

Design decisions worth knowing:

* **One IO thread.** `DatabaseManager` owns a single-threaded executor. Snapshots are taken on the
  calling thread, serialization and writing happen on the IO thread, so a save can never observe a
  half-updated database while the game keeps running.
* **Revision-based caches.** `StorageDatabase` bumps a revision on every mutation. The search index
  is rebuilt only when the revision, the resolver generation or the query changes; the response
  itself is memoised on the full filter tuple. Typing never rescans the database.
* **Position index.** Records are de-duplicated through a `(dimension, x, y, z)` index covering both
  halves of a double chest, so opening the left or the right half updates the same entry.
* **Virtualised lists.** Only visible rows are rendered and hit-tested, so a database with tens of
  thousands of containers scrolls at full frame rate.
* **Compass maths is testable.** The HUD arrow uses `navigation.DirectionHelper`, a plain-Java
  conversion (`bearing = atan2(-dx, dz)`, `relative = bearing - yaw`, sector = `round(angle / 45)`).
  It is unit tested against an independent camera-basis model, because the sign of the yaw is easy
  to get wrong and the symptom (arrow mirrored left/right) is only visible in game.
* **Client-thread only game access.** Chunk load state and distances are read through
  `ClientQueryContext` on the client thread; the IO thread only sees plain data objects.

---

## 5. Implemented features

* Automatic indexing of chests, double chests, trapped chests, barrels, shulker boxes (all colours,
  including modded `*shulker_box` blocks), hoppers and dispensers/droppers.
* Double chests are one logical storage; both halves are stored and the primary is the lower
  coordinate pair, so opening either half updates the same record.
* Only container slots are read; the debounce (10 ticks + content hash) prevents per-frame writes and
  hopper-driven write storms.
* World-scoped JSON database with atomic saves, rolling backups, corruption recovery, export,
  import and clear.
* Search by localized name (any language), English/pretty name, item id, partial and multi-word
  queries, including modded items.
* Per-storage count, total count and number of storages; freshness and chunk-load status.
* Full GUI: search window, storage list, details, settings; GUI-scale aware, remembered size,
  keyboard navigable, tooltips, RU/EN localisation.
* Filters (chest / double / barrel / shulker, loaded-only), sorting by count, distance, type,
  coordinates, name and last scan.
* Markers with direction/distance HUD strip, per-marker colours and labels, toggle all, clear all,
  per-storage toggle, current-dimension and loaded-chunk gating.
* Four rebindable hotkeys in their own category; no conflicts with vanilla bindings.
* Robustness: unknown container types, missing/renamed items, corrupt JSON, duplicate writes, world
  switch during a save, unloaded chunks, content changes and missing translations never throw.

## 6. Known limitations

* **Shulker boxes inside chests are not expanded.** A shulker box found in a chest is recorded as an
  item; only shulker boxes you open yourself are indexed as storages. (Recursive expansion is
  planned for a later version.)
* Data is only as fresh as the last time you opened a container. The UI always shows the last-scan
  time and marks entries whose chunk is not loaded as unverifiable.
* The index is built per world/server. Containers in other dimensions are stored and searchable, but
  their blocks are never queried — only their recorded contents are shown.
* Markers are drawn as vanilla line outlines (no model/shader dependency); "through blocks" rendering
  is limited to what the vanilla line layer allows. Line width is a vertex attribute in 1.21.11, so the
  geometry is handed to vanilla's `VertexRendering.drawOutline` instead of being written by hand.
* Markers write into an **own** buffer and draw in `BEFORE_DEBUG_RENDER`, the stage Fabric reserves for
  lines and debug-style content. The world renderer's shared buffer is never written to nor flushed by
  this mod — doing that is what broke the following GUI pass. Failures in the markers, the HUD strip or
  the container button are logged at most once every 5 s and disable only that feature.
* End tables, enchanting tables, horse inventories and other special handlers are not indexed in
  1.21.11 (the detection layer is extensible but those handlers are not classified yet).
* Localised item names come from the client's language; if a language file is missing a name, the
  mod falls back to a prettified item id rather than failing.

## 7. Build, test and download

The CI job compiles both source sets, runs the unit tests, packages the mod and then **verifies the
jar itself** (the mod metadata, the mixin config, the language files, the entrypoint classes and the
fact that the mixin's `@Shadow` fields were remapped to intermediary names). A build only counts as
green when all of that passes.

Current status: **compile ✔ · 36 unit tests ✔ · jar verification ✔** (CI run linked from the
repository's Actions tab).

The tests cover:

| Suite | Cases |
| --- | --- |
| `DatabaseSerializerTest` | JSON round-trip, world header, corrupt input, unknown/invalid entries |
| `StorageDatabaseTest` | position index, de-duplication of both double-chest halves, updates, removal, revision counter |
| `DirectionHelperTest` / `DirectionHelperReferenceTest` | compass convention for all four view directions, exhaustive cross-check against a camera-basis reference, sector sweep, normalisation and same-position guards |
| `SearchManagerTest` | English name, Russian name and prefix, item id and partial id, modded items, multi-word queries, aggregation, loaded-chunk filter, type filter, sort by count, response caching, empty query, ender chest exclusion |

### Downloading the jar

* **Release page:** `https://github.com/Nort8985/ChestSearch/releases/latest` — the attached
  `chestsearch-1.0.3.jar` is built from the latest commit by CI and passes the jar verification
  step. Older versions (`1.0.0`) stay in the release list and are never overwritten.
* **Actions tab:** the `Build` workflow uploads `chestsearch-artifacts` (the jar plus the compiler,
  test and packaging logs) for every green run.
* **Locally:** `./gradlew build` → `build/libs/chestsearch-1.0.3.jar`.

Release automation: *Actions → Build → Run workflow*, fill in `release_tag` (e.g. `v1.0.4`) and
optionally tick `prerelease`. An empty tag means a normal build without publishing.

Rebuilding an old release: fill in `source_ref` (a tag or a full SHA) — the code is checked out from it
and the release is pinned to that same commit. When the commit contains `.github/workflows` files GitHub
does not let the workflow token create a tag on it, so push the tag first
(`git push origin <sha>:refs/tags/<tag>`); the step then attaches the release to the existing tag
(`--verify-tag`).

## 8. Version history

Versions only ever go up: every fix gets its own number and its own release (`1.0.1`, `1.0.2`, …).
Published releases are never overwritten, so the previous version stays downloadable.

| Version | Changes |
| --- | --- |
| `1.0.3` | The real "the interface disappears" fix: markers no longer write into the world renderer's **shared buffer** or flush it by hand (own buffer, `BEFORE_DEBUG_RENDER`), the "CS" container button and the HUD strip are guarded by a rate-limited `RenderGuard` (at most one log line per 5 s), installing the database on join can no longer take the tick down, and re-entering a world no longer leaves the database empty. |
| `1.0.2` | The database is keyed by the world's **save folder** instead of its display name: renaming a world no longer loses the index, and two worlds with the same name no longer share one. Existing databases are picked up automatically on the first join. |
| `1.0.1` | Fixed "the interface disappears": markers are drawn through vanilla `VertexRendering.drawOutline` (line width is a vertex attribute in 1.21.11, not a uniform), and marker rendering, the HUD strip and every window are wrapped in guards so a failure cannot take the whole GUI down. Logs now contain a `Waypoint markers active (...)` line. |
| `1.0.0` | First release: container indexing, search, search window, storage list and details, markers and HUD strip, hotkeys, database persistence. |

## 9. Testing notes and limits of the verification

* The mod is compiled against Minecraft 1.21.11 and Yarn `1.21.11+build.6` by CI on every push; no
  compiler warnings or errors are suppressed.
* Pure-Java logic (database, search, geometry, filtering) is unit tested on the JVM.
* Client-only behaviour (scanning, rendering, input) needs a running game client, which is not
  available in this build environment. Those code paths were checked against the 1.21.11 Yarn
  mappings (every method, field and mixin target is resolution-checked by the compiler, and the
  packaged mixin is inspected for remapped shadow fields). In-game smoke testing is the remaining
  manual step.
* The "disappearing interface" fix is verified by compilation and by reading the 1.21.11 API, not by an
  in-game run (there is no Minecraft client in this environment). What to check in a live client:
  markers render, the HUD strip shows, windows open and close, and `logs/latest.log` contains
  `Waypoint markers active (...)`, which proves the marker code actually ran.
* Markers, the HUD strip and every ChestSearch window are wrapped in guards: a failure is logged once
  and the feature is skipped, instead of throwing inside the frame and taking the whole GUI (including
  the main menu) down with it.

## 10. Licence

CC0-1.0 — see `LICENSE`.
