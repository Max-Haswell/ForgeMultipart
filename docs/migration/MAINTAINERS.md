# ForgeMultipart maintainer constraints

These constraints explain the build and runtime machinery. The supported API is in the [Java API index](../API.md),
the wire format is in [PROTOCOL.md](../PROTOCOL.md), differences from the Scala version are in
[DIVERGENCES.md](DIVERGENCES.md), and release checks are in [MANUAL_CHECKS.md](MANUAL_CHECKS.md). Keep this guide about
current mechanisms, not port history.

## Remaining work

1. **Validate 2.1.0 in game.** The automated suites run headless. Rendering, client startup, old worlds and multiplayer
   need the [manual checks](MANUAL_CHECKS.md) on a client and a dedicated server.
2. **Remove the Extra Utilities bridges** once Extra Utilities 1.2.12 leaves the pack. The trigger is a pack build
   whose scan (`tools/AbiScan.java`) no longer lists `extrautilities-1.2.12.jar`; record that scan with the release notes.
   Then delete `TileMultipart.partList()`, `MicroMaterialRegistry.getIdMap()`, `MaterialRenderHelper$` (fold it into
   `MaterialRenderHelper`) and the deprecated `registerParts(IPartFactory, ...)`, empty the expected set in
   `ScalaReferenceTest`, and list their rows in the `REMOVED` allowlist of `AbiResolutionTest`. Drop the Extra Utilities
   check in `MicroblockRecipeHandler` too: it hides FMP's own recipes while their page exists. Do it in one change: the
   Scala check, the ABI check and the dev-jar example compilation all move together.
3. **Measure performance** with the [protocol below](#performance-validation).

## Build and runtime boundaries

- Preserve a Java 8 artifact with equivalent startup, gameplay, serialization and network behavior. The target
  modern-runtime policy spans Java 17–26; validate packaged releases on the selected supported runtime. Equal
  throughput across Java versions is not required. The deobfuscated Forge test runner uses Java 8; the current
  modern dedicated-server run tasks are not a substitute for packaged validation.
- `enableModernJavaSyntax = true` is Jabel: newer syntax, compiled to Java 8 bytecode. It does not add library classes.
  Use no API newer than Java 8 and no language feature that needs one (records, sealed types).
- The only uses of the Scala library are the two Extra Utilities bridges, `TileMultipart.partList()` and
  `MicroMaterialRegistry.getIdMap()`. `ScalaReferenceTest` fails on any other reference in FMP's classes, and
  `runFunctionalTestServer` on any in the classes it generates. Forge supplies the library at compile time and runtime.
- Verify that all three `@Mod` annotations in the dev and release artifacts carry the artifact's version.
- The multipart block takes its texture name from CodeChickenLib's blank icon (`blank_16`), a texture generated in
  memory with no file behind it. Tools that resolve an icon name to a file therefore find nothing unless the jar
  ships one, so `assets/minecraft/textures/blocks/blank_16.png` (transparent 16x16) is part of the resources.
  Keep it in step with the name; `BlankIconTextureTest` fails if it disappears, or if it stops being a transparent
  16x16 image. In game it is inert: CodeChickenLib replaces the atlas entry with its own blank icon.
- A client world has no save directory: `World.getSaveHandler()` returns a `SaveHandlerMP`, which is not a
  `SaveHandler`. Anything that reaches the world save must be gated on `world.isRemote` and must not cast the
  handler (`ISaveHandler.getWorldDirectory()` is enough). Upstream's `TickScheduler` did both and crashed the
  client on join; `TickSchedulerClientWorldTest` guards the scheduler, and `runFunctionalTestServer` cannot,
  because a dedicated server never has a client world.
- GTNHLib is compile-only here. Its fastutil compile classpath does not grant a runtime dependency. Declare that
  dependency explicitly before using fastutil in ordinary code; require profiling evidence for such a change.

## Mixin compiler constraints

- Traits are Java source traits only. `JavaTraitRegistration` rejects a class with a ScalaSignature by name, because
  such a class would otherwise fail later with an unrelated error.
- A trait may extend one other trait, which is registered first if it was not yet; there is no multiple inheritance.
  FMP's client microblock traits are therefore single-parent chains, for example `MicroblockClientTrait` ←
  `TMicroOcclusionClientTrait` ← `CommonMicroblockClientTrait` ← `FaceMicroblockClientTrait`.
- Register traits by name. A class literal can load the untransformed input before FMP rewrites it. This is why
  `MicroblockClass.baseTrait()` and `clientTrait()` return names.
- FMP's microblock traits implement same-name interfaces (`FaceMicroblock`, `CommonMicroblockClient`, ...). Other mods
  link the interfaces, so keep their names and descriptors; the `*Trait` classes are internal.
- Metadata keys distinguish dotted/slashed names; byte-cache publication normalizes and invalidates only that key.
  Parse failures retain bytes, null results are cached, load failures retry, and dump failures follow publication.
  Ordinary duplicate `define` errors remain reflection-wrapped; direct LinkageError handling is case-sensitive and
  its null-message behavior is characterized. Do not silently alter these.
- `TileMultipartClient` and the `scalatraits` classes are transformed into interfaces at runtime, so at runtime they
  are not subtypes of `TileMultipart`. Never assign the result of `BlockMultipart.getClientTile` to a `TileMultipart`
  variable directly: the compiler writes a stack map frame that the JVM rejects with a `VerifyError` as soon as the
  class loads, on the client and on a dedicated server alike. Keep the `TileMultipart.class.cast(...)` that
  `BlockMultipart` and `MultipartRenderer` use. Unit tests run without the transformer and cannot catch this; only
  `runFunctionalTestServer` does.

## Contracts to preserve

Other mods link, reflect on or store all of the following. Changing one is a breaking change.

- **Linked members.** Every row of the pack scan in `src/test/fixtures/abi/` keeps resolving, and each owner stays a class
  or an interface as it is now. `AbiResolutionTest` checks this on every build.
- **Names used by reflection.** `TileMultipart`, `BlockMultipart` and `ButtonPart` are looked up by class name.
  `MicroMaterialRegistry.registerMaterial` is found by name alone, so keep exactly one public method with that name.
  `ConsumerReflectionCompatibilityTest` pins it and a few fields that older releases of other mods write.
- **Saved data.** The tile's `parts` list, each part's `id`, the built-in part type strings, and the microblock
  `material` and `shape` fields. Material names are the persistent identity; keep the remaps for renamed ones.
- **Material IDs.** Numeric IDs belong to one run and are agreed at login. `writeMaterialID`/`readMaterialID` and
  `materialName`/`materialID` must round-trip, except that a remapped name gives its replacement's ID, or the missing
  material's if the replacement is not registered.
- **Part order.** The part list, NBT, descriptions, binding and ray-trace hit indices all use one order.
- **Moving a tile.** A live tile can be removed, given new coordinates and reinserted. Parts get `onWorldSeparate`, then
  `onMoved` and `onWorldJoin`, without a new tile object.
- **Placement checks.** `canAddPart` and `canReplacePart` call `occlusionTest(List, TMultiPart)`, which generated tiles
  override. Lifecycle callbacks go through `forEachPart`.
- **Disconnect reasons.** `MultipartDisconnectException` keeps the historical `DC: ` message prefix, and the client
  packet handler still accepts a plain `RuntimeException` carrying it, so jars built against earlier releases disconnect
  with readable text instead of crashing.
- **Tick scheduling equality.** `ChunkTickScheduler` stores ticks in a list and matches entries with `equals`, so two
  equal parts share one entry owned by the first object, and a part may implement `equals` without a usable `hashCode`.
  `TickSchedulerEqualityRegressionTest` pins this and `SavedTickLoadingFunctionalTest` reflects on the `tickList` field
  name and type: do not turn it into a hash map, and keep the hand-over lookup in `receiveMoved` identity-based.

## Trait and dispatch rules

- A superclass method wins over a Java interface default. Audit implementors and existing `super` call sites;
  `PostMicroblock.occlusionTest` is a concrete example. `TScheduledPacketPart.readMask` is the static-helper pattern
  for an interface method shadowed by a superclass.
- Common code must not call a member that Forge strips on one side. The mods hold a side-specific `proxy` instance
  (`MultipartProxy_serverImpl` / `_clientImpl`, and the same for microblocks); call lifecycle methods on that, not on
  static facades. `@SideOnly(CLIENT)` members such as `MicroblockClass.clientTrait()` do not exist on a dedicated server.
- Linked static and instance rows with the same signature force some facades (`FaceMicroClass`, `FacePlacementGrid`,
  `MicroRecipe`) to be static-only classes that hold an `INSTANCE` of a private nested class. Check
  `AbiResolutionTest` before merging the two.
- Keep the `_$eq` setters on `Microblock` and the material classes. They are linked API despite their Scala names.
- Registered Java trait classes become interfaces at runtime. Consumer calls must use stable base/capability
  types, not raw class/field opcodes. See [tile access](../api/TILE_TRAIT_ACCESS.md) and
  [custom trait authoring](../api/CUSTOM_TILE_TRAITS.md).
- Put inherited calls, inherited field access, argument-owned field access and primitive-array allocation in an
  ordinary helper outside the trait transformer. Use `Object` parameters when a trait-to-base cast must survive
  javac; a raw subclass parameter can cause javac to omit the required cast.
- Trait inputs cannot carry an `InnerClasses` attribute; anonymous classes, lambdas and string switches need
  transformer-specific scrutiny. Keep callbacks in named helper classes. Static initializers are rejected.
  Mark runtime-only fields `transient` when generated `copyFrom` must not copy them.
- Abstract mixin methods remain interface contracts until implemented by a later mixin. Source constructors must
  be no-argument; registration removes the superclass call and its argument evaluation but retains field initialization.
- Java API examples must compile against the packaged dev jar with Scala excluded. Do not overload a method whose
  other variant has a Scala type: javac needs the type on the classpath to resolve the call.

## Release versioning

One number, two spellings. The git tag names the release and the files; the version the mod reports to FML is the same
tag in semver form, and `build.gradle` derives both from it:

| Where | Value on tag `v4` | Source |
| --- | --- | --- |
| Git tag, GitHub release, jar file names | `v4` | the tag: `com.palantir.git-version` puts it into the Gradle version, and the build keeps it as the archive version over the `Forge.Multipart` archive base name -
`Forge.Multipart-v4.jar`, `-v4-dev.jar`, `-v4-sources.jar` |
| Version FML sees (`@Mod(version = ...)` and `mcmod.info`) | `4.0.0` | `releaseTag.substring(1) + ".0.0"` in `build.gradle`, which feeds the generated `codechicken.multipart.Tags` and `${modVersion}` in `mcmod.info` |

The tag itself cannot be that second number: dependent mods and [the API docs](../API.md) declare
`ForgeMultipart@[2.0.0,)`, FML sorts `v4` below `2.0.0`, and every such dependent would refuse to load. `v1` reporting
`2.0.0` instead of `1.0.0` is the same constraint seen from the other side: it was built before this rule and stays as
published.

A release is one command pair, then the workflow does the rest:

```powershell
.\gradlew.bat clean spotlessApply checkstyleTest build
# build/libs/Forge.Multipart-<tag>.jar must exist; check the version inside it before tagging:
#   unzip -p build/libs/Forge.Multipart-v5.jar mcmod.info   ->   "version": "5.0.0"
git tag v5
git push origin v5
```

Pushing the tag runs `.github/workflows/release-tags.yml`: it assembles the jar, creates the GitHub release named after
the tag, and applies the page format below to it.

### Release page

The page shape below is a rule, not a preference: every release uses it unchanged, and both sections are in Russian.

| Part | Rule |
| --- | --- |
| Headings | `### Внесённые изменения` and `### Установка` - third level, exactly these two |
| Table | columns `#`, `Описание изменений`, `Коммит`; one row per change; the description opens with a bold sentence naming the file or class, the commit cell links the commit (`https://github.com/<owner>/<repo>/commit/<sha>`). The link must resolve: fill the SHA in after the change commit is final, because `--amend` rewrites it, and `tools/release_notes.py` prints a warning when a row points at a commit the clone does not have |
| Divider | a single `---` between the table and the install section |
| Install | four numbered steps: the plain jar goes into `mods/`, `-dev` and `-sources` are development artifacts, and the last step states the mod version inside the jar and the `ForgeMultipart@[2.0.0,)` range |
| Nothing else | no compare link to the previous release, no summary above the table, no auto-generated "What's Changed" block |

`tools/release_notes.py <tag>` emits exactly this skeleton, and the `format-release` job of
`.github/workflows/release-tags.yml` applies it to the release the reusable workflow has just created. The job checks out
with `fetch-depth: 0`, because the generated table needs the previous tag to be in the clone.

The table comes from `release-notes/<tag>.md` when that file exists: that is where a hand-written grouped table lives,
and it is required when the commits need grouping or when the history starts before the previous release (see
`release-notes/v1.md`). Otherwise the rows are generated from the commit subjects between the previous version tag and
`<tag>`.

```powershell
python tools\release_notes.py v5   # preview the page before tagging
```

## Verification

`AbiResolutionTest` resolves every reference that a pack scan recorded against the compiled classes. A failure means a
shipped mod would no longer link: restore the member, or add the row to the test's `REMOVED` allowlist with a reason
once no supported release needs it. It does not see reflective member lookups; `ConsumerReflectionCompatibilityTest`
pins the known ones.

```powershell
.\gradlew.bat spotlessApply checkstyleTest build
.\gradlew.bat runFunctionalTestServer
.\gradlew.bat --stop
.\gradlew.bat clean spotlessApply checkstyleTest build
.\gradlew.bat runFunctionalTestServer
```

Use the clean run before a release or after removing classes. Stop the daemon if Windows holds build outputs open.
Verify packaged class version 52, and that the two mod-version literals (`Tags.VERSION`, `mcmod.info`) agree
with each other and stay inside the range the docs declare; the tag itself only names the artifact.

JUnit reports are under `build/test-results/test/` and `run/server/junit-out/`; inspect counts, failures, errors and
skips. The Forge task rejects missing/failed reports. Keep that CI gate required. Generated dumps are under
`run/server/asm/multipart/`; assert a nonzero expected inventory and investigate differences before normalizing
proven debug/private-name changes. Headless client-body probes do not validate actual client loading or GPU output.

Use Forge for world/registry initialization and FakePlayer cases. Error-path logging needs initialized registries;
shared global state must be restored between tests. Headless class-initialization failures can differ between the
first and subsequent calls, so probes use `LinkageError` rather than one exact subclass. Archived test mods lacking
current registered content need disposable worlds to avoid missing-mapping prompts; restore server configuration.

To refresh the scan, run `java tools/AbiScan.java "<instance>/.minecraft/mods" ForgeMultipart` on JDK 17+, compare
full rows with `src/test/fixtures/abi/gtnh-daily-910-consumers.txt`, and point `AbiResolutionTest` at the new file. A
static resolver cannot see runtime-generated `scalatraits` accessors, which the Forge smoke test covers instead.

## Performance validation

Profile typical, busy and explicitly labeled stress scenes: mixed ticking/redstone tiles, placement/occlusion,
chunk transitions and previews, frame moves, client microblocks/halos, multiplayer packets, startup and first-use
class generation. Historical focused results do not establish current whole-pack gains.

Record world/snapshot, pack and FMP revisions, hardware, JVM/flags/heap, graphics/view distance, part/trait counts and
repeatable actions. Restore equivalent state. Compare baseline versus changed FMP with all other mods fixed. Keep
runtime/configuration fixed and separate cold startup from warmed play, CPU-bound from GPU-bound scenes.

Start with five independent runs per variant, alternate order, match warm-up/measurement/profiling overhead, and
extend noisy runs. Report medians and variability, absolute units and relative differences; derive p95/p99 from
sufficient within-run samples. Include allocation, GC, retained/peak heap, cold latency and packet costs where relevant.
Confirm timing without profiling if overhead matters. A helper ratio is not an FPS/TPS claim.

Before editing, define the hypothesis, measured site and benefit above noise. Keep raw baselines and record commands,
commits, correctness checks, controls, regressions and acceptance decisions. Validate representative pack scenes.
Below-noise results are valid; no fixed speedup target or speculative optimization is required.

The existing focused harness runs with an accepted local server EULA:

```powershell
.\gradlew.bat runFunctionalTestServer "-Pforgemultipart.profileFunctionalTests=true"
jfr summary run/server/forgemultipart-baseline.jfr
jfr view --width 220 hot-methods run/server/forgemultipart-baseline.jfr
jfr view thread-allocation run/server/forgemultipart-baseline.jfr
```

Profile mode overwrites ignored `run/server/forgemultipart-profile.txt` and `forgemultipart-baseline.jfr`.
The text's `startEpochMillis`/`nanos` identify phase windows; allocation counts use HotSpot per-thread counters.
Java 8 recordings expose TLAB events, not `ObjectAllocationSample`, so recent JDK `allocation-by-site` views are
not a valid summary. Consult `ForgeMultipartProfileWorkload` for current workload sizes and phases.
