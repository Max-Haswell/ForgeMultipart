# Release notes

For mod authors who depend on ForgeMultipart (FMP).

- [v10](#v10---a-blank-icon-file-for-tools-that-read-block-icons): a blank icon file for tools that read block icons.
- [v9](#v9---joining-a-server-no-longer-crashes-the-client): joining a server no longer crashes the client.
- [v8](#v8---nei-recipe-page): a recipe page in NEI, open to other mods.
- [v7](#v7---faces-culled-across-block-boundaries): no dark seam where translucent panels meet.
- [v6](#v6---microblocks-can-be-switched-off): microblocks can be switched off, the config speaks Russian.
- [v5](#v5---the-mod-version-follows-the-release-tag): the mod reports `5.0.0` for release `v5`.
- [v2](#v2---first-release-of-this-fork): mod version `2.0.0`, the failure-path hardening pass.
- [2.1.0](#210---scala-removed): the Scala-shaped API is gone.
- [2.0.0](#200---the-java-port): the Java port, and what breaks when you rebuild an older integration.

# v10 - a blank icon file for tools that read block icons

`BlockMultipart` names its texture after CodeChickenLib's blank icon, which is a texture generated in memory as
`blank_16` and has no file behind it. Tools that resolve a block's icon name to a resource therefore found nothing
for ForgeMultipart: GTNH-Web-Map logged `Resource assets/minecraft/textures/blocks/blank_16.png for mod
ForgeMultipart not found` on every start.

The jar now ships that file, a fully transparent 16x16 PNG. Nothing changes in game, because CodeChickenLib
replaces the atlas entry with its own blank icon; the file exists for the tools. A missing or non-transparent file
fails `BlankIconTextureTest`.

The published files carry a new base name: `Forge.Multipart-v10.jar`, `-v10-dev.jar` and `-v10-sources.jar`.
It is set explicitly as the archive base name in `build.gradle` instead of following the checkout
directory name, and `tools/release_notes.py` prints the same names.

Release `v10` reports `10.0.0` to FML (see [release versioning](migration/MAINTAINERS.md#release-versioning)).

# v9 - joining a server no longer crashes the client

The client crashed while joining a server, before the world appeared. `TickScheduler.WorldTickScheduler` loaded
its saved clock from the world save on every world, and a client world's save handler is a `SaveHandlerMP`: it is
not a `SaveHandler`, so the cast threw `ClassCastException` inside `WorldEvent.Load`.

A client world now keeps no scheduled ticks of its own: the clock starts from the world time, as in a world that
never saved, and nothing is written. The `SaveHandler` cast is gone in favour of `ISaveHandler.getWorldDirectory()`.
Server worlds persist exactly as before.

The crash came from upstream code inherited unchanged by the port: the same cast still breaks 1.12.2 FMP on world
save. Every release of this fork up to `v8` crashed when a client joined a server.

Release `v9` reports `9.0.0` to FML (see [release versioning](migration/MAINTAINERS.md#release-versioning)).

# v8 - NEI recipe page

- **NEI:** a Microblock Crafting page shows how to cut and glue microblocks. While Extra Utilities is installed, its own
  page shows FMP's own recipes instead, and the page keeps to the recipes other mods registered.
- **`IMicroMaterialRecipe`:** [recipes that take any microblock material](api/MATERIAL_RECIPES.md). FMP's NEI page shows
  those of every mod, and a lookup of a microblock goes to the material it is made of.

Release `v8` reports `8.0.0` to FML (see [release versioning](migration/MAINTAINERS.md#release-versioning)).

The `v8` tag was re-cut after the first release: `MicroOcclusion.neighbourMask` declared its tile local as
`TileMultipart`, but the game replaces `TileMultipartClient` with an interface, so the class failed bytecode
verification on a dedicated server. The explicit `TileMultipart.class.cast` that the rest of the code base uses is
back, and `v7` was re-released with the same fix. `spotlessCheck` is clean again as well.

# v7 - faces culled across block boundaries

Microblock faces were culled only against parts in the same block, so a wall of translucent panels showed a dark line
at every block boundary. A face that lies on a block boundary is now skipped when a microblock of the same material in
the next block fully covers it. Hollow covers never count on their slot side, and a post cut in two counts per segment.

Client rendering only: saves, networking and part behavior are unchanged, and draws outside world rendering - items,
the placement preview, schematics - keep their previous masks, because the culling reads the world through
`CCRenderState.lightMatrix` and stays off when it is not set. `MicroOcclusion.neighbourMask` is public so that a mod
drawing its own microblock faces can ask for the same mask. Ports upstream 2.1.1 (PR #69).

Release `v7` reports `7.0.0` to FML (see [release versioning](migration/MAINTAINERS.md#release-versioning)).

# v6 - microblocks can be switched off

`config/multipart.cfg` has a new option, `enableMicroblocks`, on by default. With `false` ForgeMicroblock registers no
content at all - the five microblock classes, their materials, the saws, the stone rod, the crafting recipes, the event
handler and the NEI subsets - while ForgeMultipart's API keeps loading for the mods that depend on it. A world that
already contains microblocks from this mod cannot load them while the option is off; it has to be turned back on.

Every option in `multipart.cfg` and the generated `microblocks.cfg` now carries a Russian comment, and the Russian
localisation covers every key of the English one again (`item.microblock.name`, `key.control`).

Release `v6` reports `6.0.0` to FML (see [release versioning](migration/MAINTAINERS.md#release-versioning)).

# v5 - the mod version follows the release tag

Starting with this release the version inside the jar is the release tag in semver form: tag `v5` reports `5.0.0` to
FML, while the tag still names the GitHub release and the files (`ForgeMultipart-v5.jar`). Both come from one place -
the tag - so they cannot drift apart, and nothing has to be edited by hand when a release is cut.

Why the second number exists: packs and addons declare `ForgeMultipart@[2.0.0,)`, and FML sorts a tag-shaped version
such as `v5` below `2.0.0`, which would stop those mods from loading. The API is unchanged, and the documented range
resolves against this release.

Releases up to `v4` report `2.0.0`: that is the version they were built with.

# v2 - first release of this fork

**The release is called `v2`; the mod version stays `2.0.0`,** so the `ForgeMultipart@[2.0.0,)` range that packs and
addons declare keeps resolving (see [release versioning](migration/MAINTAINERS.md#release-versioning)). No API is
removed, renamed or re-signed; every change sits in an error or lifecycle path, and each one has a regression test or a
scenario in the [manual checks](migration/MANUAL_CHECKS.md).

- A part index outside the tile's part list in a client packet ends the connection through
  `MultipartDisconnectException`, the same path a missing tile already used, instead of an uncaught
  `IndexOutOfBoundsException` from the network handler. The wire text still starts with `DC: `, so old servers and
  clients keep parsing it.
- `TickScheduler.scheduleTick` and `loadRandomTick` now throw an `IllegalStateException` naming the operation and the
  part when it is not bound to a tile, instead of an `ArrayIndexOutOfBoundsException` from `partList.get(255)`.
  `TileMultipart.getWriteStream` reports `IllegalArgumentException` for a part that is not in the tile.
- A corrupt `multipart.dat` is logged instead of silently falling back to world time; a missing one stays silent.
- `MultipartSPH` drops per-player network state on logout and all transient network state when the server stops, so a
  rejoin or a world switch cannot reuse entity IDs from the previous session.

# 2.1.0 - Scala removed

**This release breaks the old Scala binary API, although the version is a minor one.** FMP is now plain Java. The
Scala types, `X$` companion objects and `$class` helpers that 2.0.x kept for old jars are removed.

**If you migrated to the [Java API](API.md) in 2.0.x, there is usually nothing to do.** The exceptions are the static
forwarders and changed types listed below. A jar that still links the old API
fails with `NoSuchMethodError` or `NoClassDefFoundError`.

Who is affected: a scan of the mod jars in GTNH daily `2026-12-21+910` found one mod still linking
Scala types, Extra Utilities 1.2.12. What it needs is [kept for now](#kept-for-extra-utilities). Every
other FMP reference in that pack resolves against 2.1.0, checked on each build by `AbiResolutionTest`. A pack
also needs Schematica `1.13.5-GTNH` or newer, the first release that uses the Java API.

## Removed, and what to use instead

| Removed | Use |
| --- | --- |
| `X$.MODULE$.method(...)` on any companion object | The static method on `X`, for example `MultipartGenerator.generateCompositeTile`, `MicroblockGenerator.create`, `MicroblockProxy.sawStone()`, `MultiPartRegistry.registerConverter` |
| A companion passed as an object, for example `FacePlacement$.MODULE$` or `MissingMicroMaterial$.MODULE$` | `X.INSTANCE`, on the placements, placement grids, shape classes, `MissingMicroMaterial`, `MicroRecipe` and the item renderers |
| Trait helpers such as `TCuboidPart$class`, `TNormalOcclusion$class`, `TFacePart$class` | The interface default, or the forwarders in [trait composition](#2-silent-behavior-changes-recompiled-scala-trait-composition) |
| `MultiPartRegistry.registerParts(IPartFactory2, Seq)` and `registerParts(Function2, Seq)` | [`registerPartFactory(IPartFactory2, String...)`](api/PART_REGISTRATION.md) |
| The private Scala map `MultiPartRegistry$.…$$typeMap` | [`MultiPartRegistry.getPartFactory(String)`](api/FACTORY_LOOKUP.md) |
| `TileMultipart.partList_$eq(Seq)`, `loadParts(scala.collection.Iterable)` | [`setPartList(List)`, `loadPartList(Collection)`](api/PART_LOADING.md) |
| `TileMultipart.operate(Function1)` | [`forEachPart(Consumer)`](api/PART_TRAVERSAL.md), which is now also the hook to override |
| `TileMultipart.occlusionTest(Seq, TMultiPart)` | [`testOcclusion(Collection, TMultiPart)`](api/OCCLUSION.md) to query, `occlusionTest(List, TMultiPart)` to override |
| `TileMultipart.getOrConvertTile2(World, BlockCoord)` | [`getOrConvertTileResult(World, BlockCoord)`](api/TILE_CONVERSION.md) |
| `TileMultipart.renderID()`, `renderID_$eq(int)` | [`getRenderID()`, `setRenderID(int)`](api/RENDER_ID.md) |
| `NormalOcclusionTest.apply(Traversable, Traversable)` | [`NormalOcclusionTest.testBoxes(Iterable, Iterable)`](api/OCCLUSION.md#box-versus-box-queries) |
| `BlockMultipart.reduceMOP(MovingObjectPosition)` | [`BlockMultipart.hitPartIndex(MovingObjectPosition)`](api/HIT_PART.md) |
| `MultipartGenerator$.generateCompositeTile(TileEntity, scala.collection.Iterable, boolean)` | [`MultipartGenerator.generateCompositeTile(TileEntity, Iterable, boolean)`](api/COMPOSITE_GENERATION.md) |
| `BlockMicroMaterial.createAndRegister(Block, Seq)` | A loop over `createAndRegister(block, meta)` |
| `BlockMicroMaterial.createAndRegister(Block, Seq, String oldName)` | A loop over `createAndRegister(block, meta, BlockMicroMaterial.materialKey(block), oldName)`. **Not** the three-argument `int` overload: its last argument is the current name, not the old one, so materials would be saved under the wrong name |
| `BlockMicroMaterial.createAndRegister(Block, Seq, String name, String oldName)` | A loop over `createAndRegister(block, meta, name, oldName)` |
| `ItemMicroPartRenderer.renderItem(ItemRenderType, ItemStack, Seq)`, same on `ItemSawRenderer` | `INSTANCE.renderItem(ItemRenderType, ItemStack, Object...)` |
| `MultipartSaveLoad.loadingWorld_$eq(World)` | `MultipartSaveLoad.setLoadingWorld(World)` |
| `MultipartCompatiblity.canAddPart_$eq(Function4)` | `MultipartCompatiblity.setPlacementCheck(PlacementCheck)` |
| `channel()` and `registryChannel()` on the packet handlers | `MultipartSPH.CHANNEL` and `MicroblockSPH.CHANNEL` |
| Registering a compiled Scala trait with `registerTrait` | A [Java source trait](api/MICROBLOCK_EXTENSIONS.md). FMP rejects a Scala trait with an `IllegalArgumentException` that names it |

Removed without a replacement, because no scanned mod used them:

- `MicroRecipe.getSaw` and `splitMap`, `BlockMicroMaterial.toolClasses` and `TIInventoryTile.slotMap`
- the static setters and lifecycle methods on `MultipartProxy` and `MicroblockProxy`
- the `aBounds`, `occBounds` and `pBoxes` setters on the shape classes
- the static lifecycle methods on `MultipartMod` and `MicroblockMod`
- the classes `MultipartPH` and `MicroblockPH`

The static forwarders to instance methods are gone too. Call these on `INSTANCE` instead:

- the shape classes, for example `FaceMicroClass.getName()`; `getClassId()` and the bounds getters are still static
- `FacePlacement`, `CornerPlacement`, `EdgePlacement` and `HollowPlacement`: everything, for example
  `FacePlacement.opposite(slot, side)`
- `EdgePlacementGrid` and `CornerPlacementGrid`: `render`, `drawLines`, `getHitSlot` and `glTransformFace`
- `FacePlacementGrid`: `drawLines` and `glTransformFace`; `render` and `getHitSlot` are still static
- `MissingMicroMaterial`: everything except `key()`, which is still static
- `MicroRecipe`: `matches`, `getRecipeSize` and `getRecipeOutput`
- `ItemMicroPartRenderer`: everything except `renderHighlight`, which is still static
- `MultipartCPH`, `MultipartSPH`, `MicroblockCPH` and `MicroblockSPH`: `handlePacket`, and `handshakeRecieved` on the two
  `SPH` classes; the other methods are still static
- `MultipartEventHandler` and `MicroblockEventHandler`: everything
- `ItemSawRenderer`: everything, including the saw models from `models`, `handle`, `holder` and `blade`

## Changed types

| Member | Now |
| --- | --- |
| `MicroblockClass.baseTrait()` and `clientTrait()`, for mods that define their own shape | Return the Java trait's class name as a `String`, so that FMP can register it without loading it |
| `MicroblockPlacement.gtile()` | Returns `TileConversionResult` |
| `HollowMicroblockClient.renderHollow(...)` | Takes a `HollowCuboidRenderer` instead of a `Function5` |
| `HollowMicroClass.pBoxes()` | Returns `java.util.List[]` |
| `RedstoneInteractions.fullVanillaBlocks()`, `MultipartSaveLoad.converters()` | Return `java.util.Set` and `java.util.List` |
| `TPartialOcclusionTile.partialOcclusionTest`, `ConfigContent.handleIMC`, `MultipartSPH.onTickEnd` | Take a `java.util.List` |
| `ASMMixinFactory`, `ASMMixinCompiler` and `StackAnalyser` | Java collections, `null` instead of `Option`, varargs instead of `Seq`. `ScalaSignature` and its readers, `ByteCodeReader` and `ByteCodecs` are gone |

## Changed behavior

- **Hit data:** a multipart ray trace stores FMP's own index object in `ExtendedMOP.data` instead of a `Tuple2`. Read
  the index with `hitPartIndex`.
- **Part lists:** `jPartList()` always returns an unmodifiable list. It cannot be backed by a caller's mutable
  sequence any more.
- **Errors:** invalid internal shape and slot values, and unknown packet types, throw `IllegalArgumentException`
  instead of `scala.MatchError`.

## Kept for Extra Utilities

Extra Utilities 1.2.12 is closed source and cannot be migrated. These stay, `@Deprecated`, until it leaves the pack:

- `TileMultipart.partList()`: a Scala view of the current list. Use `jPartList()`.
- `MicroMaterialRegistry.getIdMap()`: a `Tuple2[]` copy of the ID map. Writing to it no longer changes the map; Extra
  Utilities only reads it. Use [`materialCount()`, `materialName(int)` and `getMaterial(int)`](api/MATERIAL_ENUMERATION.md).
- `MultiPartRegistry.registerParts(IPartFactory, String...)`. Use
  [`registerPartFactory(IPartFactory2, String...)`](api/PART_REGISTRATION.md).

The first two are the only code in FMP that needs the Scala library, which Forge 1.7.10 ships. `MaterialRenderHelper$`
also keeps its name for Extra Utilities, but it is an ordinary Java class.

# 2.0.0 - the Java port

FMP's implementation moved from Scala to Java. 2.0.x still linked jars compiled against 1.7.x; 2.1.0 does not. The rest
of this page is for rebuilding an integration written against the Scala version.

Recompiling can break in three ways, in descending order of how badly they fail. The
[consumer migration checklist](api/MIGRATION_CHECKLIST.md) turns them into concrete checks. Smaller behavior differences
are in the [divergence ledger](migration/DIVERGENCES.md).

## 1. Linkage errors: the generated tile traits

Six types were Scala traits, which compile to an interface plus a `$class` helper. They are now concrete Java classes
in the dev jar, and Forge's transformer rewrites them back into interfaces at load time. `javac` and `scalac` see a
class, emit `invokevirtual` or `getfield`, and the JVM then rejects it against the runtime interface.

| Type | Recompiled call fails with |
| --- | --- |
| `scalatraits.TRedstoneTile` | `IncompatibleClassChangeError` |
| `scalatraits.TSlottedTile` | `NoSuchFieldError` on `v_partMap` |
| `scalatraits.TTileChangeTile` | `IncompatibleClassChangeError` |
| `scalatraits.TFluidHandlerTile` | `IncompatibleClassChangeError` |
| `scalatraits.TRandomDisplayTickTile` | `IncompatibleClassChangeError` |
| `TileMultipartClient` | `IncompatibleClassChangeError` |

**Target the stable capability interface instead of the raw dev-jar class.** Note the package: the types that break are
in `codechicken.multipart.scalatraits`, the replacements are not.

| Instead of | Use |
| --- | --- |
| `scalatraits.TRedstoneTile.openConnections(side)` | `codechicken.multipart.IRedstoneTile.openConnections(side)` |
| casting to `scalatraits.TSlottedTile` and writing `v_partMap` | `codechicken.multipart.TileMultipart.refreshPartSlots(part)` |
| reading `scalatraits.TSlottedTile.partMap(slot)` | `codechicken.multipart.TileMultipart.partMap(slot)` |

`refreshPartSlots` clears value-equal entries from the live array and dispatches the bind chain once. Keep your own
validation and state change before the call, and your sound, notification, description and scheduling order after it.
See [stable tile capability access](api/TILE_TRAIT_ACCESS.md) for the full contract and worked examples.

## 2. Silent behavior changes: recompiled Scala trait composition

**This is the dangerous one - it compiles cleanly and does the wrong thing at runtime.**

A Java interface cannot supply a Scala trait's class supertype or its linearization. The traits below now only declare
these methods, and the ones that `TMultiPart` or `Item` already has satisfy them. So recompiling
`extends TMultiPart with TCuboidPart` silently selects `TMultiPart`'s empty methods instead of the cuboid
implementations, and your part loses its collision boxes rather than failing to build. Forward explicitly:

| Trait | What to do when recompiling |
| --- | --- |
| `TCuboidPart` | Extend `JCuboidPart`, or forward subparts, collision boxes and breaking rendering to its statics |
| `TNormalOcclusion` | Combine `NormalOcclusionTest.apply(this, other)` with the intended super chain explicitly. Audit existing `super.occlusionTest` calls: they no longer route through the old trait |
| `TIconHitEffects` | Override `addHitEffects(hit, renderer)` → `IconHitEffects.addHitEffects(this, hit, renderer)` and the two-argument `addDestroyEffects(hit, renderer)` → `IconHitEffects.addDestroyEffects(this, renderer)`. Don't override the deprecated one-argument `addDestroyEffects(renderer)`, even though the old trait did |
| `TItemMultiPart` | Forward `onItemUse` to `JItemMultiPart`; the inherited `Item` method otherwise wins |
| `TRandomUpdateTick` | Implement `onWorldJoin` as `TickScheduler.loadRandomTick(this)` |
| `TScheduledPacketPart` | Forward `read` to `TScheduledPacketPart.readMask(this, packet)` |

`TFacePart`, `TEdgePart`, `TSlottedPart`, `IRedstonePart` and `Saw` need no forwarder: `TMultiPart` and `Item` don't
declare their methods, so the interface defaults apply. Where FMP has a deprecated overload, forward the
non-deprecated one.

## 3. Compile errors: Scala source syntax

These fail loudly at build time, so they are the safe category.

- An FMP `object` used as a value becomes `X.INSTANCE` where there is one. Its methods are static on `X`, or on
  `X.INSTANCE` for the types [listed under 2.1.0](#removed-and-what-to-use-instead).
- Application sugar becomes an explicit `.apply(...)`, e.g. `NormalOcclusionTest.apply(...)`.
- `x.partList(i)` becomes `x.jPartList.get(i)`.
- Scala property assignment needs the Java method, e.g. `part.shape_$eq(...)`, `part.material_$eq(...)`.
- `operate { p => ... }` becomes `forEachPart` with a `java.util.function.Consumer`.
- The Face, Corner, Edge and Post bounds facades are Java static array getters, so they need an extra empty argument
  list before the index: `aBounds()(index)`.
- `IDWriter`'s function properties are ordinary methods: `write(MCDataOutput, int)` and `read(MCDataInput)`.
- `TileCache.map()` is a Java `Map`, `add` and `remove` return nothing, and `apply` returns null instead of `None`.
- `ControlKeyModifer.isClientPressing = x` becomes `setClientPressing(x)`, and `map()` is a Java `Map`.
- `ControlKeyHandler.wasPressed` becomes `ControlKeyHandler.INSTANCE.wasPressed()`.
- The `logger` of the `codechicken.multipart` and `codechicken.microblock` package objects is now
  `MultipartProxy.logger()` and `MicroblockProxy.logger()`.

# Adopting the Java API

You do not have to convert your mod to Java. A Scala mod can call the Java surface directly, and the documented
entry points compile with no Scala on the classpath. Start at the [Java API index](API.md).

Direct typed calls are the intended end state, not reflection. For optional integration, isolate FMP-typed code in a
compatibility class loaded only after mod-presence and version checks, and test both the absent and present cases.

The documented Java surface is what later releases keep: `jPartList`, `forEachPart`, `registerPartFactory`,
`refreshPartSlots`, `IRedstoneTile` and the other entries in the index. A raw dev-jar class such as
`scalatraits.TRedstoneTile` is never the right target, even when a failing rebuild seems to suggest it.
