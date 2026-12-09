# Slimeworks-exclusive rainbow slabs and stairs (prototype)

Owner requested new slabs and stairs in addition to the 24 existing rainbow
blocks. These are new Slimeworks content, not a claim of legacy parity.

## Planned native IDs and palettes

- `rainbow_slab`, `rainbow_stairs`: 16 dye colors.
- `rainbow_slab_xmas`, `rainbow_stairs_xmas`: white/red/green.
- `rainbow_slab_valentine`, `rainbow_stairs_valentine`: pink/magenta.
- `rainbow_slab_halloween`, `rainbow_stairs_halloween`: orange/black.

Use the existing `slimeworks` namespace. Proposed survival yields follow vanilla
shaped crafting: three authentic matching Rainbow Concrete blocks -> six slabs,
six -> four stairs. Exact grids, mirrored stairs and inventory transactions must
be implemented and tested before registering recipes. Keep all editions
year-round, as with current holiday blocks.

## Why this needs a different implementation

Vanilla colored concrete is a full block. Do not replace a slab or stair with
colored concrete and thereby change its collision or suffocate players. Use
actual vanilla slab/stair block data as the collision carrier. Rebar's public
block-texture API provides packet-based item displays for custom block visuals,
including partial-block bounding-box centering; see the pinned
[RebarBlock](https://github.com/pylonmc/rebar/blob/0.46.1-26.3/rebar/src/main/kotlin/io/github/pylonmc/rebar/block/RebarBlock.kt)
and [BlockTextureEntity](https://github.com/pylonmc/rebar/blob/0.46.1-26.3/rebar/src/main/kotlin/io/github/pylonmc/rebar/entity/packet/BlockTextureEntity.kt).
This is a candidate renderer, not a proven animation transport. Verify color
refresh delivery to viewers, no z-fighting/occlusion issues, corner changes,
waterlogging and the fallback appearance without the pack before enabling it.
Do not add one real display entity or scheduler per block.

## First milestone implemented

The checked-in 43-state collision manifest covers three slab states (bottom,
top, double) and forty stair states (two halves, four facings, five shapes).
The offline generator builds each state's geometry for all sixteen vanilla
concrete textures, 688 block models and their render item definitions, plus
eight planned inventory item definitions. No copied texture files, no global
vanilla model overrides. All generator output is isolated, deterministic,
and refuses a nonempty output directory.

```sh
python3 scripts/generate_rainbow_shape_models.py build/rainbow-shape-prototype
python3 -m unittest discover -s scripts/tests -v
```

The native Paper harness independently compares the collision mask of all 43
states, including waterlogging where valid, with the same manifest. This
checks physical geometry, not client rendering. The current owner-approved
565-row release ZIP is untouched; no new items or recipes are registered yet.

## Before playable registration

1. Verify all 43 collision states and model assets in CI.
2. Prove packet model refresh for a bounded shared palette update; preserve
   server-side native slab/stair block data, chunk and viewer lifecycle.
3. Implement native placement and safe same-variant slab stacking, exact
   one/two-item break drops, corner updates, protection checks and restart
   persistence. Never combine unrelated vanilla or differing seasonal slabs.
4. Allocate eight nonconflicting mapping rows, integrate generated models into
   the matching staged resource pack, and validate release ZIP + direct JAR.
5. Add survival recipes, guide links, real-client and load/performance tests.

No production behavior, dependencies, existing block IDs or release assets are
changed by this prototype.

## Native shape renderer candidate (second milestone)

The eight planned families now have original Java catalog and block classes.
Model keys are precomputed once per palette/geometry state. The candidate
uses real stone slab/stair carriers, selects the generated shape model from
actual block data, and changes only packet texture metadata on a palette
advance. It leaves all collision, half, facing, corner and waterlogging
properties intact. It avoids eagerly creating a texture for an unseen shape
and does not start a new scheduler.

A CI-only fixture registers all eight actual Rebar block schemas temporarily,
checks their packet texture item data for every state and palette, and removes
the schemas before the test ends. Production registration remains disabled.
This fixture does NOT test receipt of packets by real players or whether
the visual layer covers the underlying stone carrier correctly. The direct
namespaced model candidate requires a matching resource pack; fallback for
players without the pack is not solved. Rebar's own dirty metadata transport
and per-tick texture traversal still need connected-player and load testing.
No approved pack or item registry has been changed.

## Same-phase geometry reconciliation

The renderer now compares the desired geometry/palette model against the
actual initialized packet texture metadata on each admitted update. This
repairs a geometry change even when the palette phase has not advanced, and
replaces the stale overlay with the air model when a loaded carrier is no
longer valid. Unseen shapes still do not initialize a texture. The fixture no
longer manually refreshes the texture after changing geometry, and checks
foreign-carrier cleanup and same-phase recovery in addition to all states.
No new listener or scheduler; this is still a CI-only candidate, not a
survival placement or client rendering guarantee.

## Shared bounded animation

Both full rainbow blocks and candidate slabs/stairs now enter the same
existing event-fed animation queue. One position cap and one per-batch budget
apply to the mixed population. Full blocks still use native material changes;
partial blocks update packet metadata only. No independent shape timer or
unbounded overflow queue is introduced. Lifecycle removal uses instance
identity, preventing an older unload callback from evicting a replacement.

The native fixture temporarily registers shape schemas and exercises real
Rebar place/break callbacks, mixed FIFO batches, duplicate/cap admission,
overflow readmission, physical state preservation, lazy textures, stale
carrier eviction and idle shutdown. Actual scheduler timing under connected
load and Rebar's separate texture traversal are not certified. The eight
shapes still have no production registry entries, crafting, pack integration
or safe slab merging implementation.


## Native drop candidate

The unregistered shape class now returns its own registry item for normal
breaks: one for a stair or single slab and two for a double slab. A foreign
carrier, unloaded chunk or no-drop context returns nothing. The native
fixture temporarily registers item templates as well as block schemas and
checks every geometry for exact quantity and identity, repeat-call isolation,
and no-drop behavior. These are direct drop-hook assertions, not a simulated
survival inventory or proof that real block-break events deliver the items.
Production registration stays disabled until matching-family slab merge and
placement accounting, actual event delivery, restart and pack gates pass.

## Direct slab merge admission preview

The gated shape candidate can now preview a direct merge only on the exposed
face (top of a bottom slab, bottom of a top slab). It requires the current
loaded native block instance and an exact same-family registry item template
with a legal positive stack count. Vanilla items, other palettes, stairs,
double slabs and other clicked faces are rejected. The returned double-slab
geometry is detached and dry; neither inventory nor block data is changed.
The native fixture exercises this decision across every palette and face,
including waterlogged single slabs, and checks that mutating a proposal does
not affect the next preview. Exact-head CI pending.

This is not a player event adapter or a complete placement transaction.
Side/adjacent merges, protection, collision, actual water updates, creative
handling, hand selection and one-item debit/rollback remain unimplemented.
The caller must revalidate against current block and hand before commit.
No production registration or pack changes.


## Dry direct merge transaction preparation

The prototype now has a separate dry-only preparation path. It checks the
newly occupied half-block using Paper's collision query (blocks, hard entities
and world border) and a local overlapping-entity query to conservatively
reject other entities, including dropped items. The latter query is spatially
limited to half a block but its result size depends on local entity density.
It never runs on a timer. Waterlogged slabs are rejected until fluid handling
is implemented. The detached proposal snapshots geometry, exact held stack,
clicked face and creative mode, supplies the one-item survival remainder (null
for an exhausted stack), and can recheck current identity, hand, geometry and
collision before commit. Its getters cannot mutate internal snapshots.

Native fixtures exercise dry top/bottom slabs for all palettes, exact debit,
creative no-debit, defensive copies, stale quantity/mode/water state and a
real overlapping armor stand. This is still preparation only: no player event,
protection approval, actual inventory/world writes, physics, rollback or real
player collision has been verified. Exact-head CI pending. Production remains
disabled. Paper API: https://javadocs.papermc.io/paper/26.3/org/bukkit/RegionAccessor.html#hasCollisionsIn(org.bukkit.util.BoundingBox)


## Dry direct merge commit candidate

The CI-only candidate now has a synchronous authorized commit primitive. Its
caller must already have selected a stable hand slot and obtained protection
approval; it does not implement either. It performs an exact one-slot debit
(no write in creative), verifies that debit and rechecks geometry, native
identity, mode and collision before setting the dry double slab without
physics. It verifies the final block and slot and rejects replay of an attempted
plan. On failure it restores only the known double geometry of the same loaded
native block, and refunds only after the original geometry is confirmed and
the slot still contains the exact debit remainder. Unexpected state is left
for explicit reconciliation rather than overwritten. No production listener,
registration, or timer was added. This is not crash-atomic or Folia-ready.

The native fixture uses a real Bukkit inventory, all four palettes and both
halves, survival/creative one- and three-item stacks, unrelated slot preservation,
repeat attempts, stale slots and a proxy injecting ignored/throw-after/foreign
slot writes. Exact-head CI pending. Block-setter failure injection, player hand
routing, protection hooks, physics/client synchronization, restart and actual
survival event delivery are still gated. No pack or platform change.

## Post-write rollback and reentry checks

The authorized dry merge plan is now claimed before invoking any inventory or
mode callback, including failed preflight attempts. Mode is read before the
final slot and geometry checks so a synchronous callback cannot hide a changed
slot or carrier behind a successful return. Preflight exceptions before any
write no longer attempt reconciliation. A native fixture attempts reentry and
injects a changed mode, unrelated slot stack, or foreign carrier immediately
after the real double-slab write. Expected behavior is one debit for the outer
merge, full refund only for confirmed original geometry and matching debit,
no overwrite of foreign state, and no replay. This is post-write fault
injection, not injection into the block setter itself. Exact-head CI pending.
No actual player event adapter, protection approval, fluid or crash-atomic
transaction is certified. Production shape registration remains disabled.

## Candidate survival crafting

The eight original shape families now have a shared shaped recipe catalog.
Three authentic matching Rainbow Concrete items in any single horizontal row
produce six slabs. Six in either mirrored stair pattern produce four stairs.
All twenty exact grids reuse the existing Enhanced Crafting Table inventory
planner, including its Output Chest routing and capacity/rollback guards.
The catalog refuses missing or mismatched block/item schemas. All normal
plugin constructors continue to exclude it; only the explicit CI validation
factory enables it. The fixture temporarily registers the actual proposed
model/PDC templates and exercises all twenty grids, exact quantities,
stacking, repeated clicks, mixed palettes, model-only spoofs and full
local/external output. No public guide entries, live recipe registration,
resource-pack change or client placement claim is made.

## Candidate recipe registry admission

Exact-head CI 47715171865 passed the twenty candidate recipe grids and native
inventory/backpressure suite. The catalog now also checks each concrete input's
registered item template, block key, base carrier and block class before using
the registered item factory as its ingredient. A CI-only fixture checks that
missing and incompatible shape schemas fail closed, restores its temporary
schema and then runs the full twenty-grid suite. This does not test missing
concrete schemas by removing live production registrations. No production
shape registration, pack change, placement authorization or release.

## Candidate single-block placement guard

Pinned Rebar's BlockListener rejects a vanilla placement into an existing
Rebar block and runs the native item's prePlace at LOWEST and place at
MONITOR. The candidate shape item now checks the actual event at both
boundaries, including cancellation, canBuild, exact authentic item, registered
carrier/class, loaded position and absence of another native block. A slab
placement is additionally refused if the original replaced state was a slab
or if the resulting geometry is DOUBLE. Thus one native item cannot claim
two units after vanilla merging. Non-player item placement is intentionally
denied by this candidate; direct BlockStorage fixture creation is separate.

The temporary native fixture calls the real hooks with Bukkit event snapshots
and a synthetic player, observes a cancellable PreRebarBlockPlaceEvent, then
uses the actual Rebar block factory and break path to check one native drop
for valid single shapes. It also probes stale/late cancellation and double
slab rejection. Normal production registration is still disabled. This is
not a real-client BlockPlaceEvent dispatch, a guarantee of protection-plugin
compatibility, or an adapter for authorized same-family dry merges. Actual
survival debit/rollback, adjacent/side merges, saved-world and visual/pack
gates remain outstanding.

## Gated direct-face interaction adapter

The candidate now routes a main-hand right-click on a loaded native slab to
its existing dry merge transaction. It snapshots the selected hotbar slot,
checks the exact event item, survival/creative mode and world, suppresses
vanilla behavior for a prepared candidate, and requires an explicit external
authorization callback before any inventory or geometry write. It rechecks
the selected slot, mode and world after authorization and during commit.
No default-allow authorizer or production listener is installed. Offhand,
waterlogged and adjacent/side merging remain unsupported. Authorization must
be implemented against real protection semantics before registration; a
synthetic callback is not equivalent to protection-plugin compatibility.

The native fixture exercises actual Bukkit storage and registered shape
blocks across all four slab palettes and both halves, with proxy players and
synthetic interaction snapshots. It checks denial, stale selected slot and
mode, defensive authorization geometry, survival debit, creative no-debit,
and replay suppression. CI pending. Real event ordering, client sync, fluid
handling, crash/restart and measured load remain unverified.

## Native saved-world shape regression

The dry merge interaction candidate passed exact-head CI 47722893568.
The two-boot native harness now stages twenty shapes in a remote chunk:
each palette's upper/lower slab and paid double slab, plus upper/lower
oriented stairs. Four doubles are created using the existing authorized
one-item debit rather than directly writing double geometry. An ordinary
vanilla double slab acts as an identity-isolation control. Temporary
schemas are registered before the chunk is loaded on each boot and retained
through the first shutdown. The second boot checks actual Rebar block
identity, saved geometry/waterlogging, model selection after phase advance,
and exact one/two-unit native drops through the real break path. Clean up
temporary schemas only after the blocks have been removed. No production
registry, guide, dependency, scheduler or owner pack change is introduced.
Exact-head CI pending; real-client appearance, arbitrary chunk lifecycle,
protection integration, fluid merging and crash durability remain separate.

## Gated guide catalog

Add a detached guide-validation constructor; normal installations do not
show the new shape items. Magical Gadgets and the Enhanced Crafting Table's
Utility and Component Recipes now share the candidate Rainbow Slabs and
Stairs catalog. Eight family pages expose all three slab-row patterns or
both stair orientations from the authoritative candidate crafting catalog.
Each preview keeps native ingredient/result identities, exact quantities and
links back to the same station. English names are supplied for all eight
proposed native item IDs. The CI-only fixture inspects actual GUI slots
and page links while the temporary schemas exist, and verifies that the
ordinary guide stays unchanged even during validation. No new production
registration, resource pack mutation or release.

## Guide regression repair and isolated resource-pack extension

CI 47723906145 reached the guide fixture after passing candidate crafting
but failed its category assertion. The actual page is created with
`category_magical_gadgets`, not `magical_gadgets`. Correct the key and report
the count separately; keep all 31-entry, shared station, and 20-pattern
checks. Explicitly forbid installing the validation-only guide.

The new development-only pack builder accepts only the exact staged owner
v0.0.2 SHA-256. It appends eight reserved native mappings (2200566–2200573),
688 generated block models, 688 matching packet-render item definitions, and
eight inventory definitions. All existing ZIP member bytes except the
mapping CSV remain identical; that CSV's original bytes are retained as its
prefix. The added numbers are reservations, not legacy overrides. No
Minecraft namespace entries or existing artwork are rewritten.

```sh
python3 scripts/build_rainbow_shape_pack.py build/libs/SlimeworksResourcepack.zip build/rainbow-shapes-preview.zip
```

The explicit shape-aware static audit permits only the exact generated
render-only definitions and checks all generated JSON against the model
generator. Ordinary release audits remain strict. Unit tests exercise the
actual owner base, preserved content, deterministic assembly, checksum
rejection, and a damaged render definition. The preview is not shipped as
a third installation artifact and is not the approved production pack.
Client rendering (including no-pack behavior), protection authorization,
and live load testing are still outstanding.

## Invisible-carrier renderer candidate

The guide repair and isolated pack assembly passed exact-head CI 47724572131.
The packet texture candidate now follows Rebar's default `minecraft:air`
item-model carrier rather than sending an unknown Slimeworks model ID to
clients without the matching pack. Only the display copy receives a leading
custom-model-data string selector; existing native/state strings and other
custom-model-data components are retained. Ordinary inventory item models
and drops are unchanged. The 688 exact geometry/color routes are generated
into a single new `assets/minecraft/items/air.json` definition with an empty
fallback (including invalid/stale carrier selectors). The isolated owner
base has no such definition; assembly refuses collisions. This is a
standalone preview and must not replace or silently override another
resource pack's air dispatcher when packs are combined.

The native fixture checks carrier and selector metadata, same-phase geometry
reconciliation, mixed animation budget, stale overlay clearing, and restored
shape selection. Offline tests check all 688 routes and empty fallback, the
expanded pack contents and rejection of a corrupted dispatcher. Actual
client rendering and no-pack appearance are not certified by these tests.
The ordinary two-file output retains the exact owner v0.0.2 pack; neither
production shape registration nor claim authorization has been enabled.

## Fail-closed claim protection bridge

Rebar's pinned block placement listener refuses placement into an existing
native block, so a synthetic BlockPlaceEvent is not a safe permission
probe for merging. Instead the gated merge listener accepts an explicitly
registered Bukkit service implementing `RainbowSlabMergeProtection`.
A merge requires the dedicated default-false `slimeworks.rainbow.merge`
permission, Rebar's own item-use check, and affirmative authorization by
exactly one live protection provider. Missing, ambiguous, withdrawn,
disabled, denying, or throwing providers fail closed. The provider must
consult all applicable claim/protection systems; no generic permission
or operator status substitutes for an actual claim decision. Do not
register a provider that always returns true on a production server.

The native fixture uses the real ServicesManager with controlled
providers to check all major service outcomes and exact one-item debit
via the candidate listener. It also checks that approval is invalidated
if its provider unregisters during the callback. No production listener
or provider is installed by default. Actual integration with a chosen
claim plugin, real event ordering and connected-player verification
remain necessary before enabling merges in production.

### Synchronous authorization reentrancy

The candidate adapter is primary-thread-only. A single scoped guard shared
by listener instances refuses nested candidates before another provider call;
this also bounds recursion targeting a different loaded native slab. It
releases the guard in `finally` and reasserts denial for every claimed event
before returning, even when an authorization callback resets cancellation.
This does not control later independent Bukkit listeners or establish
Folia support. The native fixture exercises nested dispatch through a second
listener instance and callback cancellation reset, while checking geometry
and inventory conservation. The production listener remains unregistered.

## Opt-in playable preview distribution (test servers only)

Separate Gradle task `rainbowPreviewDistribution` and PR workflow build
two direct files in `build/rainbow-preview/`: the distinctly named
`Slimeworks-0.0.1-rainbow-preview.jar` and its expanded
`SlimeworksResourcepack.zip`. Normal installation/release outputs remain
the exact owner v0.0.2 base and omit the preview digest. The preview JAR
embeds the SHA-256 of its paired expanded pack.

After CI passes, use a disposable Paper 26.3 / Rebar 0.46.1 test server.
Install only the preview JAR, copy its matching ZIP to
`plugins/Slimeworks/SlimeworksResourcepack.zip` AND apply that pack to the
client. Set `rainbow.preview-shapes: true` in config and restart.
The ordinary JAR cannot activate shapes, and missing/mismatched pack
rejects activation. A preview-world marker warns against downgrade; it
cannot protect a world from arbitrary plugin removal. Back up the test
world and do not use production data.

Preview startup registers all eight shapes, the shared guide and crafting
catalog, and the protected direct-merge listener. Without a real protection
provider and explicit permission, merging remains denied. The preview
workflow tests actual installed registry/guide/listeners, twenty crafts,
placement hooks and full saved-world restart. No real clients or actual
claim plugins are used. The ordinary CI/release workflow remains unchanged.

## Preview activation negative checks

Separate the filesystem-only pack/digest/marker gate from Bukkit startup.
Validate it before registering any Rebar items. Unit-test ordinary startup,
missing embedded digest, malformed/overlong manifests, missing or non-file
pack, oversized/wrong pack, successful paired startup and repeat startup,
changed pack after activation, downgrade refusal, and an invalid marker
directory. The gate bounds both manifest and actual pack reads, never
replaces an existing marker, and fails closed on an unexpected marker
filesystem error. These small test payloads exercise the SHA-256 contract;
the existing preview workflow audits the actual expanded ZIP and boots
Paper/Rebar separately. No production activation, resource-pack change
or actual claim integration is added.

## Direct-face refusal closes vanilla fallback

Both ordinary and paired preview CI passed at `43e240ba` (runs
47731180428 and 47731180432). The opt-in listener now claims slab-item
clicks on the exposed half of a loaded native single slab before hand,
identity, waterlogging, collision or authorization validation. Refusals
retain event denial, including offhand clicks, mixed or vanilla carriers,
waterlogged slabs, stale inventory and a block-only denial from another
listener. Side/adjacent clicks are not intercepted by this narrow guard;
Rebar placement checks still apply. A direct exposed-face refusal is
intentional: the native block must not become a two-item drop through a
fallback vanilla merge. No waterlogged merge is enabled.

The native fixture checks these paths for both slab halves and all four
palettes with synthetic interaction snapshots and real Bukkit storage.
Exact-head CI pending. This does not certify subsequent listener ordering,
client behavior, actual claim adapters or Folia. Ordinary installations
remain unchanged; no platform or release change.
