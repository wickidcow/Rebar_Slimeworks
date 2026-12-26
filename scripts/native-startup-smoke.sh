#!/usr/bin/env bash
# CI-only: boot real Paper 26.3/Rebar against a disposable world, including default and opt-in restarts.
# Tests dispenser crafting, authoritative native PDC identity, and restart survival.
set -euo pipefail
ROOT="$(pwd)"
TMP="$(mktemp -d)"
SERVER_PID=""
cleanup() {
    if [[ -n "$SERVER_PID" ]] && kill -0 "$SERVER_PID" 2>/dev/null; then
        kill "$SERVER_PID" 2>/dev/null || true
        wait "$SERVER_PID" 2>/dev/null || true
    fi
    rm -rf "$TMP" || true
}
trap cleanup EXIT
mkdir -p "$TMP/plugins"
# Catch indentation/duplicate item-key regressions before the expensive boots.
python3 - "$ROOT/src/main/resources/lang/en.yml" <<'PY'
import re, sys
from pathlib import Path
text = Path(sys.argv[1]).read_text(encoding="utf-8")
keys = []
for line in text.splitlines():
    match = re.fullmatch(r"( *)([a-z0-9_]+):\s*", line)
    if match and (match.group(2).endswith("_talisman") or match.group(2) == "magic_eye_of_ender"):
        assert len(match.group(1)) == 2, "Misindented talisman key: " + line
        keys.append(match.group(2))
assert len(keys) == len(set(keys)), "Duplicate talisman language keys"
assert len(keys) >= 33, "Missing core talisman language keys"
PY
curl -fL --retry 3 --max-time 80 \
    https://github.com/pylonmc/rebar/releases/download/0.47.0-26.3/rebar-0.47.0-26.3.jar \
    -o "$TMP/plugins/rebar-0.47.0-26.3.jar"
echo "89584970efa90c20658dbaf38b0631f2109ec2c0c23082406292af4ecd33ab30  $TMP/plugins/rebar-0.47.0-26.3.jar" | sha256sum -c -
VERSION="$(sed -n 's/^slimeworks.version=//p' "$ROOT/gradle.properties")"
test -n "$VERSION"
if [[ "${SLIMEWORKS_RAINBOW_PREVIEW:-0}" == 1 ]]; then
    cp "$ROOT/build/rainbow-preview/Slimeworks-$VERSION-rainbow-preview.jar" "$TMP/plugins/"
    mkdir -p "$TMP/plugins/Slimeworks"
    cp "$ROOT/build/rainbow-preview/SlimeworksResourcepack.zip" "$TMP/plugins/Slimeworks/"
    printf 'rainbow:\n  preview-shapes: true\n' > "$TMP/plugins/Slimeworks/config.yml"
else
    cp "$ROOT/build/libs/Slimeworks-$VERSION.jar" "$TMP/plugins/"
fi
cp "$ROOT/build/native-test/SlimeworksNativeChecks.jar" "$TMP/plugins/"
curl -fL --retry 3 --max-time 60 \
    -H 'User-Agent: Slimeworks-CI/0.0.1 (https://github.com/wickidcow/Rebar_Slimeworks)' \
    https://fill.papermc.io/v3/projects/paper/versions/26.3/builds/273 \
    -o "$TMP/paper.json"
PAPER_URL="$(jq -er '.downloads["server:default"].url' "$TMP/paper.json")"
PAPER_SHA="$(jq -er '.downloads["server:default"].checksums.sha256' "$TMP/paper.json")"
[[ "$PAPER_URL" == https://fill-data.papermc.io/* ]]
[[ "$PAPER_SHA" == "2279e4e07120679c8847eee24565b37494b8189b7fd9f33767a3757f2f041364" ]]
curl -fL --retry 3 --max-time 120 "$PAPER_URL" -o "$TMP/paper.jar"
echo "$PAPER_SHA  $TMP/paper.jar" | sha256sum -c -
cd "$TMP"
echo "eula=true" > eula.txt
cat >server.properties <<EOF
server-ip=127.0.0.1
online-mode=true
level-type=minecraft:flat
generate-structures=false
view-distance=3
simulation-distance=3
pause-when-empty-seconds=-1
EOF
mkfifo minecraft.stdin
exec 3<>minecraft.stdin

run_phase() {
    local phase="$1"
    echo "Starting isolated Paper/Rebar validation phase: $phase"
    local cut=false
    if [[ "$phase" == SLIMEWORKS_NATIVE_FURNACE_CUT_READY ]]; then cut=true; fi
    local after=false
    if [[ "$phase" == SLIMEWORKS_NATIVE_FURNACE_AFTER_DONE ]]; then after=true; fi
    java -Xms512M -Xmx2G -Dslimeworks.native.furnaceCut="$cut" \
        -Dslimeworks.native.beforeExchange="${2:-false}" -Dslimeworks.native.afterExchange="$after" \
        -jar paper.jar nogui <&3 >server.log 2>&1 &
    SERVER_PID="$!"
    local passed=false
    for n in $(seq 1 210); do
        # Only rely on the stable Slimeworks startup signature; adding new
        # core machines must never silently invalidate a two-boot smoke test.
        if grep -Fq 'loaded | Rebar addon | report issues:' server.log \
            && grep -Fq 'Done (' server.log \
            && grep -Fq "$phase" server.log; then
            passed=true
            break
        fi
        if ! kill -0 "$SERVER_PID" 2>/dev/null; then break; fi
        if grep -Fq 'SLIMEWORKS_NATIVE_DISPENSER_FAIL' server.log; then break; fi
        if grep -Eq 'Error occurred while enabling Slimeworks|Could not load plugin.*Slimeworks|Exception.*Slimeworks|Failed to load plugin.*Slimeworks' server.log; then break; fi
        sleep 1
    done
    if [[ "$passed" != true ]]; then
        tail -n 170 server.log
        return 1
    fi
    grep -F "$phase" server.log
    if [[ "$cut" == true ]]; then
        # Only the child JVM in this temporary world. For the separate fuel
        # fixture, stop once with a saved tile but no debit trailer and once
        # with a debit trailer but no independent save acknowledgement.
        if [[ "${2:-false}" == false ]]; then
            grep -F 'SLIMEWORKS_NATIVE_FUEL_CRASH_PASS cut' server.log
            echo 'save-all flush' >&3
            for n in $(seq 1 45); do
                if grep -Fq 'Saved the game' server.log; then break; fi
                sleep 1
            done
            grep -F 'Saved the game' server.log
            cp plugins/SlimeworksNativeChecks/fixture-fuel-source plugins/SlimeworksNativeChecks/fixture-fuel-flushed
        else
            grep -F 'SLIMEWORKS_NATIVE_FUEL_CRASH_PASS logged' server.log
        fi
        kill -KILL "$SERVER_PID"
        local code=0
        wait "$SERVER_PID" || code=$?
        SERVER_PID=""
        [[ "$code" == 137 ]]
        return
    fi
    echo 'stop' >&3
    for n in $(seq 1 45); do
        if ! kill -0 "$SERVER_PID" 2>/dev/null; then break; fi
        sleep 1
    done
    if kill -0 "$SERVER_PID" 2>/dev/null; then
        tail -n 170 server.log
        return 1
    fi
    wait "$SERVER_PID"
    SERVER_PID=""
    if grep -Eq 'Error occurred while (enabling|disabling) Slimeworks|Could not load plugin.*Slimeworks' server.log; then
        tail -n 170 server.log
        return 1
    fi
}

if [[ "${SLIMEWORKS_RAINBOW_PREVIEW:-0}" == 1 ]]; then
    run_phase SLIMEWORKS_NATIVE_PREVIEW_FIRST_PASS
    grep -F 'SLIMEWORKS_NATIVE_RAINBOW_SHAPES_STAGED' server.log
    test -f plugins/Slimeworks/rainbow-preview-world.marker
    run_phase SLIMEWORKS_NATIVE_PREVIEW_RESTART_PASS
    grep -F 'SLIMEWORKS_NATIVE_RAINBOW_SHAPES_RESTART_PASS' server.log
    test ! -f plugins/SlimeworksNativeChecks/native-await-restart.marker
    exec 3>&-
    echo "PASS: preview live registry, guide, crafting and restart"
    exit 0
fi

run_phase SLIMEWORKS_NATIVE_PHASE1_PASS
grep -F 'SLIMEWORKS_NATIVE_VILLAGERS_DISABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_STORM_DISABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ANVIL_DISABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MAGICIAN_WISE_DISABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MINER_DISABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_REMAINING_TALISMANS_DISABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_OUTPUT_CHEST_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_METALS_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_SMELTERY_MATERIAL_PREFILTER_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_COMPRESSOR_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_CARBONADO_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ADVANCED_ALLOYS_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ORE_CRUSHER_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_GRIND_STONE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_SUPPLEMENTAL_SMELTERY_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_TECHNICAL_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_CORE_COMPONENTS_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_SHAPELESS_RESERVATION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_PLACEMENT_ADMISSION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_PLACEMENT_POLICY_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_INPUT_RESERVATION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_RECOVERY_STAGED' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_INSTALLATION_STAGED' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_EMPTY_WITHDRAW_STAGED' server.log
grep -F 'SLIMEWORKS_NATIVE_ENERGY_COAL_STAGED' server.log
grep -F 'SLIMEWORKS_NATIVE_ENERGY_DEBIT_STAGED' server.log
grep -F 'SLIMEWORKS_NATIVE_CAPACITOR_HOPPER_PASS control=1' server.log
grep -F 'SLIMEWORKS_NATIVE_CAPACITOR_UNLOAD_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_CAPACITOR_CONFIRM_PASS restart=false' server.log
grep -F 'SLIMEWORKS_NATIVE_CAPACITOR_CROSS_CHUNK_PASS restart=false' server.log
grep -F 'SLIMEWORKS_NATIVE_CAPACITOR_CHARGE_PASS generator=6 capacitor=6 coal=3' server.log
grep -E 'SLIMEWORKS_NATIVE_(POSTED_UNLOAD_PASS|ENERGY_RESERVATION_STAGED)' server.log
test "$(grep -Fc 'SLIMEWORKS_NATIVE_POSTED_UNLOAD_PASS' server.log)" -eq 1
test "$(grep -Fc 'SLIMEWORKS_NATIVE_ENERGY_RESERVATION_STAGED' server.log)" -eq 2
grep -F 'SLIMEWORKS_NATIVE_POWERED_INTAKE_OWNERSHIP_STAGED' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_LIFECYCLE_GUARD_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_RECONCILIATION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_MANUAL_ISOLATION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MAGIC_WORKBENCH_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_KNOWLEDGE_FLASK_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MAGICAL_UTILITY_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ANGEL_TALISMAN_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_TRAVELLER_TALISMAN_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ANVIL_REPAIR_PREFLIGHT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ANVIL_TRANSACTION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_WISE_PREFLIGHT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_WISE_ADMISSION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MAGICIAN_ADMISSION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MINER_ADMISSION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_FIREFIGHTER_TALISMAN_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_WATER_BREATHER_TALISMAN_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_LAVA_WALKER_TALISMAN_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ENVIRONMENTAL_TALISMAN_SHARED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_WARRIOR_TALISMAN_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_KNIGHT_TALISMAN_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_COMBAT_TALISMAN_SHARED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_STORM_PREFLIGHT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_STORM_CHARGE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_STORM_IMPACT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_STORM_DAMAGE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_STORM_AIM_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_STORM_FEEDBACK_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_PORTABLE_CRAFTER_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MEDICAL_SUPPLY_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_DAIRY_CAN_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_JUICER_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ADVANCED_MEDICAL_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_INFERNAL_BONEMEAL_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ANCIENT_ALTAR_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ALTAR_PLAYER_AMBIGUITY_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ALTAR_PEDESTAL_AMBIGUITY_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ALTAR_CREDIT_SOURCE_RECHECK_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ALTAR_CAPACITY_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ALTAR_ADMISSION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ALTAR_INSTALLATION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ALTAR_REENTRANCY_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_ALTAR_ISOLATION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ELEMENTAL_RUNES_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_SHAPES_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_SHAPE_TEXTURE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_MIXED_QUEUE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_SHAPE_DROPS_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_SLAB_PREVIEW_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_DRY_MERGE_PLAN_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_DRY_MERGE_COMMIT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_DRY_MERGE_POSTWRITE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_SHAPE_CRAFT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_SHAPE_GUIDE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_SHAPE_PLACE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_MERGE_INTERACTION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_MERGE_PROTECTION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_SHAPE_REGISTRY_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_STAGED' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_SHAPES_STAGED' server.log
grep -F 'SLIMEWORKS_NATIVE_ADVANCED_RUNES_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_VILLAGER_RESET_PROBE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_VILLAGER_JOB_SITE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_LUMPS_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ARMOR_FORGE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_NETHER_PAN_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_NETHER_PAN_CRAFT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_TABLE_SAW_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MANUAL_PREFLIGHT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_PANNING_PASS' server.log
grep -F 'SLIMEWORKS_EXTERNAL_COMMIT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_CARGO_PLANNER_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_CARGO_REVALIDATION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_CARGO_EVIDENCE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_CARGO_STORAGE_POLICY_PASS' server.log
grep -F 'SLIMEWORKS_LOCAL_COMMIT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_SHARED_COMMIT_CAPACITY_PASS' server.log
grep -F 'SLIMEWORKS_STALE_COMMIT_PASS' server.log
grep -F 'SLIMEWORKS_DELIVERY_SNAPSHOT_PASS' server.log
grep -F 'SLIMEWORKS_SOURCE_SNAPSHOT_PASS' server.log
grep -F 'SLIMEWORKS_PHYSICAL_INVENTORY_ALIAS_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MANUAL_CAPACITY_DRIFT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ROUTED_OWNERSHIP_DRIFT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_LOCAL_OWNERSHIP_DRIFT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_HOPPER_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_GOO_CRAFTER_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_PEDESTAL_HOPPER_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_INTERACTIONS_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_GUIDE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_WALKING_STICKS_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_COBALT_PICKAXE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_REBAR_REPAIR_IDENTITY_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_SOULBOUND_EQUIPMENT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_BEHEADING_CRAFT_PREFLIGHT_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_VAMPIRE_BLADE_PASS' server.log
test -f plugins/SlimeworksNativeChecks/native-await-restart.marker
# The stationary network must remain protected when Paper skips move events.
buffer=plugins/SlimeworksNativeChecks
# SFI v1 has a 21-byte prefix, two 40-byte ordered layouts and two SHA-256 digests.
test "$(wc -c < "$buffer/furnace-sites.sfi")" -eq 165
sha256sum "$buffer/furnace-sites.sfi" > furnace-sites.sha256
check_journal() {
    local root
    sha256sum -c furnace-sites.sha256
    cmp "$buffer/first-order/furnace.sfj" "$buffer/fuel-owners/furnace.sfj"
    cmp "$buffer/furnace.sfj" "$buffer/fuel-owners_second/furnace.sfj"
    for root in "$buffer" "$buffer/first-order"; do
        test "$(wc -c < "$root/furnace.sfj")" -eq "$1"
        test "$(wc -c < "$root/furnace.sfe")" -eq "$((36 + ($1 - 173) / 33))"
    done
    ! cmp -s "$buffer/first-order/furnace.sfe" "$buffer/furnace.sfe" || return 1
}
check_journal 206
test "$(wc -c < "$buffer/buffer-witness")" -eq 64
test "$(wc -c < "$buffer/buffer-reservation")" -eq 64
test "$(wc -c < "$buffer/furnace-reservation")" -eq 100
sha256sum "$buffer/first-order/furnace-reservation" "$buffer/furnace-reservation" "$buffer/buffer-reservation" "$buffer/buffer-witness" "$buffer"/buffer-owners/* "$buffer"/buffer-receipts/* > buffer.sha256
cp config/paper-world-defaults.yml buffer-defaults.yml
sed -i 's/^  disable-move-event: false$/  disable-move-event: true/' config/paper-world-defaults.yml
grep -Fx '  disable-move-event: true' config/paper-world-defaults.yml
run_phase SLIMEWORKS_NATIVE_DISPENSER_PASS
grep -F 'SLIMEWORKS_NATIVE_FURNACE_JOURNAL_PASS RESERVED pairs=2' server.log
check_journal 272
mv buffer-defaults.yml config/paper-world-defaults.yml
sha256sum -c buffer.sha256
grep -F 'SLIMEWORKS_NATIVE_VILLAGERS_DISABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_STORM_DISABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ANVIL_DISABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MAGICIAN_WISE_DISABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MINER_DISABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_REMAINING_TALISMANS_DISABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_OUTPUT_CHEST_RESTART_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_RECOVERY_RESTART_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_INSTALLATION_RESTART_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_EMPTY_WITHDRAW_RESTART_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ENERGY_TILE_RESTART_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ENERGY_COAL_RESTART_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ENERGY_DEBIT_RESTART_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_CAPACITOR_PRELOAD_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_CAPACITOR_EARLY_HOPPER_PASS control=2' server.log
grep -F 'SLIMEWORKS_NATIVE_CAPACITOR_BEFORE_STORAGE_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_FURNACE_HOLD_PASS coal=3 admissions=1' server.log
grep -F 'SLIMEWORKS_NATIVE_FURNACE_PRELOAD_PASS coal=3 control=2' server.log
grep -F 'SLIMEWORKS_NATIVE_CAPACITOR_STOCK_PASS carriers=3 coal=3' server.log
grep -F 'SLIMEWORKS_NATIVE_CAPACITOR_HOPPER_PASS control=2' server.log
grep -F 'SLIMEWORKS_NATIVE_CAPACITOR_CONFIRM_PASS restart=true' server.log
grep -F 'SLIMEWORKS_NATIVE_CAPACITOR_CROSS_CHUNK_PASS restart=true' server.log
grep -F 'SLIMEWORKS_NATIVE_CAPACITOR_RESTART_PASS generator=6 capacitor=6 coal=3' server.log
grep -F 'SLIMEWORKS_NATIVE_ENERGY_ISOLATED_CREDIT_RESTART_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ENERGY_RESERVATION_RESTART_PASS' server.log
test "$(grep -Fc 'SLIMEWORKS_NATIVE_FURNACE_ORDER_STAGED' server.log)" -eq 2
grep -F 'SLIMEWORKS_NATIVE_FUEL_CRASH_PASS seed' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_INTAKE_OWNERSHIP_RESTART_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_LIFECYCLE_GUARD_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_RECONCILIATION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_POWERED_MANUAL_ISOLATION_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ANCIENT_ALTAR_RESTART_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_RESTART_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_RAINBOW_SHAPES_RESTART_PASS' server.log
test ! -f plugins/SlimeworksNativeChecks/native-await-restart.marker
# Fork the stopped, unpaid fixture so each crash gets its own world and ledger.
orders=("$buffer"/*.sfo "$buffer"/fuel-owners_second/*.sfo)
test "${#orders[@]}" -eq 2
cmp "${orders[0]}" "${orders[1]}"
test "$(wc -c < "${orders[0]}")" -eq 53
sha256sum "${orders[@]}" > order.sha256
mkdir before-exchange
cp -a world plugins/SlimeworksNativeChecks before-exchange/
run_phase SLIMEWORKS_NATIVE_FURNACE_CUT_READY
grep -F 'SLIMEWORKS_NATIVE_FURNACE_JOURNAL_PASS SEALED pairs=2' server.log
check_journal 404
grep -F 'SLIMEWORKS_NATIVE_FURNACE_ORDER_HOLD_PASS coal=3 sand=1 admissions=1' server.log
sha256sum -c order.sha256
test "$(grep -Fc 'SLIMEWORKS_NATIVE_FURNACE_PASS coal=1 produced=10 spent=5 left=5 glass=1' server.log)" -eq 2
# Test idle protection when Paper skips InventoryMoveItemEvent. Restore the
# disposable defaults before testing active burns with normal event delivery.
cp config/paper-world-defaults.yml furnace-defaults.yml
sed -i 's/^  disable-move-event: false$/  disable-move-event: true/' config/paper-world-defaults.yml
grep -Fx '  disable-move-event: true' config/paper-world-defaults.yml
run_phase SLIMEWORKS_NATIVE_FURNACE_AFTER_DONE
grep -F 'SLIMEWORKS_NATIVE_FURNACE_JOURNAL_PASS DELIVERED pairs=2' server.log
check_journal 437
test "$(grep -Fc 'SLIMEWORKS_NATIVE_FURNACE_OUTPUT_HOLD_PASS glass=1 admissions=1' server.log)" -eq 1
sha256sum -c order.sha256
grep -F 'SLIMEWORKS_NATIVE_FUEL_CRASH_PASS saved' server.log
grep -F 'SLIMEWORKS_NATIVE_FUEL_RESTORED coal=3 isolated=10' server.log
mv furnace-defaults.yml config/paper-world-defaults.yml
grep -F 'SLIMEWORKS_NATIVE_FURNACE_HOPPER_PASS' server.log
test "$(grep -Fc 'SLIMEWORKS_NATIVE_FURNACE_AFTER_PASS' server.log)" -eq 2
grep -F 'SLIMEWORKS_NATIVE_FURNACE_IDLE_ROLLBACK_PASS FIRST' server.log
grep -F 'SLIMEWORKS_NATIVE_FURNACE_IDLE_ROLLBACK_PASS SECOND' server.log
mkdir after-exchange
mv world plugins/SlimeworksNativeChecks after-exchange/
mv before-exchange/world .
mv before-exchange/SlimeworksNativeChecks plugins/
# Only the stopped-server fault injector needs these files. Keep them outside the plugin.
fixture=plugins/SlimeworksNativeChecks
mkdir unpaid
cp "$fixture/fuel-owners/owners.swr" unpaid/first.swr
cp "$fixture/fuel-owners/active.pin" unpaid/first.pin
cp "$fixture/fuel-owners_second/active.pin" unpaid/second.pin
run_phase SLIMEWORKS_NATIVE_FURNACE_CUT_READY true
grep -F 'SLIMEWORKS_NATIVE_FURNACE_JOURNAL_PASS SEALED pairs=2' server.log
check_journal 338
grep -F 'SLIMEWORKS_NATIVE_FURNACE_ORDER_HOLD_PASS coal=3 sand=1 admissions=1' server.log
sha256sum -c order.sha256
test "$(grep -Fc 'SLIMEWORKS_NATIVE_FURNACE_PAID_UNDELIVERED' server.log)" -eq 2
# Paper is stopped. Reconstruct complete staged payments from the actual paid
# bytes, before pin creation at the first site and after roster rename at the second.
for suffix in '' _second; do
    authority="$fixture/fuel-owners$suffix"
    test ! -e "$authority/next.pin" && test ! -e "$authority/next.swr" || exit 1
    if [[ -z "$suffix" ]]; then
        # Keep only a checksum for the independent comparison after recovery.
        sha256sum "$authority/active.pin" > first-paid.sha256
        mv "$authority/owners.swr" "$authority/next.swr"
        mv unpaid/first.swr "$authority/owners.swr"
        mv unpaid/first.pin "$authority/active.pin"
    else
        mv "$authority/active.pin" "$authority/next.pin"
        mv unpaid/second.pin "$authority/active.pin"
    fi
done
rmdir unpaid
proofs=("$fixture"/*.sfp)
test "${#proofs[@]}" -eq 2
sha256sum "${proofs[@]}" > furnace-proofs.sha256
# The default restart is complete. Reuse downloaded pinned binaries/world;
# configure opt-in before a fresh JVM boots the *same* ordinary install JAR.
# Only this disposable server's configuration is changed.
printf 'villagers-rune:\n  enabled: true\nstorm-staff:\n  enabled: true\nanvil-talismans:\n  enabled: true\nmagician-wise-talismans:\n  enabled: true\nminer-talismans:\n  enabled: true\nremaining-talismans:\n  enabled: true\n' > plugins/Slimeworks/config.yml
run_phase SLIMEWORKS_NATIVE_STORM_RESTART_STAGED
grep -F 'SLIMEWORKS_NATIVE_FURNACE_JOURNAL_PASS PAID pairs=2' server.log
check_journal 404
sha256sum "$buffer"/{,first-order/}furnace.sf{e,j} "$buffer"/fuel-owners{,_second}/furnace.sfj > journal.sha256
test "$(grep -Fc 'SLIMEWORKS_NATIVE_FURNACE_REPAIR_HOLD_PASS sand=1 admissions=1' server.log)" -eq 1
sha256sum -c order.sha256
grep -F 'SLIMEWORKS_NATIVE_SAVED_ORDER_PASS FIRST' server.log
grep -F 'SLIMEWORKS_NATIVE_SAVED_ORDER_PASS SECOND' server.log
grep -F 'SLIMEWORKS_NATIVE_REPAIR_REVOKED_PASS FIRST' server.log
grep -F 'SLIMEWORKS_NATIVE_REPAIR_REVOKED_PASS SECOND' server.log
test "$(grep -Fc 'SLIMEWORKS_NATIVE_REPAIR_UNLOAD_PASS' server.log)" -eq 1
test "$(grep -Fc 'SLIMEWORKS_NATIVE_REPAIR_CLAIMED_UNLOAD_PASS' server.log)" -eq 1
grep -F 'SLIMEWORKS_NATIVE_REPAIR_' server.log
grep -F 'SLIMEWORKS_NATIVE_FURNACE_PIN_PASS FIRST' server.log
grep -F 'SLIMEWORKS_NATIVE_FURNACE_PIN_PASS SECOND' server.log
sha256sum -c first-paid.sha256
test "$(grep -Fc 'SLIMEWORKS_NATIVE_FURNACE_UNLOAD_PASS' server.log)" -eq 1
grep -F 'SLIMEWORKS_NATIVE_FUEL_CRASH_PASS unconfirmed' server.log
grep -E 'SLIMEWORKS_NATIVE_FUEL_RESTORED coal=[34] isolated=0' server.log
test "$(grep -Fc 'SLIMEWORKS_NATIVE_FURNACE_RESTART_PASS unresolved=0' server.log)" -eq 2
grep -F 'SLIMEWORKS_NATIVE_FURNACE_HOPPER_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_FURNACE_GUARD_PASS' server.log
test "$(grep -Fc 'SLIMEWORKS_NATIVE_FURNACE_CYCLES_PASS coal=4 produced=40 spent=40 left=0 glass=8' server.log)" -eq 2
grep -F 'SLIMEWORKS_NATIVE_VILLAGERS_OPT_IN_PASS' server.log
grep -F 'Villagers Rune opted in:' server.log
grep -F 'Storm Staff opted in:' server.log
grep -F 'SLIMEWORKS_NATIVE_STORM_OPT_IN_PASS' server.log
grep -F 'Anvil Talismans opted in:' server.log
grep -F 'SLIMEWORKS_NATIVE_ANVIL_ENABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MAGICIAN_WISE_ENABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MINER_ENABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_REMAINING_TALISMANS_ENABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_ANVIL_OPT_IN_PASS' server.log
grep -F 'Magician/Wise Talismans opted in:' server.log
grep -F 'SLIMEWORKS_NATIVE_MAGICIAN_WISE_OPT_IN_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MINER_OPT_IN_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_REMAINING_TALISMANS_OPT_IN_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_REMAINING_TALISMANS_EFFECTS_PASS' server.log
test ! -f plugins/SlimeworksNativeChecks/native-await-restart.marker
test -f plugins/SlimeworksNativeChecks/native-storm-await-restart.marker
# Each closed pair has one forced admission record in each independent directory.
claims=()
for suffix in '' _second; do
    primary=("$fixture/fuel-owners$suffix"/*.sfq)
    mirror=("$fixture/fuel-receipts$suffix"/*.sfq)
    test "${#primary[@]}" -eq 1
    test "${#mirror[@]}" -eq 1
    test "$(wc -c < "${primary[0]}")" -eq 84
    cmp "${primary[0]}" "${mirror[0]}"
    claims+=("${primary[0]}" "${mirror[0]}")
done
sha256sum "${claims[@]}" > furnace-claims.sha256
# Same world, config and installation JAR; verify saved chest before any restaging.
run_phase SLIMEWORKS_NATIVE_STORM_RESTART_PASS
grep -F 'SLIMEWORKS_NATIVE_FURNACE_JOURNAL_PASS EXHAUSTED pairs=2' server.log
check_journal 404
sha256sum -c journal.sha256
test "$(grep -Fc 'SLIMEWORKS_NATIVE_FURNACE_OUTPUT_HOLD_PASS glass=8 admissions=1' server.log)" -eq 1
test "$(grep -Fc 'SLIMEWORKS_NATIVE_FURNACE_HANDOFF_PASS' server.log)" -eq 2
test "$(grep -Fc 'SLIMEWORKS_NATIVE_FURNACE_REPLAY_PASS' server.log)" -eq 2
sha256sum -c furnace-claims.sha256
sha256sum -c furnace-proofs.sha256
sha256sum -c order.sha256
grep -F 'SLIMEWORKS_NATIVE_ANVIL_ENABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MAGICIAN_WISE_ENABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_MINER_ENABLED_PASS' server.log
grep -F 'SLIMEWORKS_NATIVE_REMAINING_TALISMANS_ENABLED_PASS' server.log
test ! -f plugins/SlimeworksNativeChecks/native-storm-await-restart.marker
test ! -f plugins/SlimeworksNativeChecks/native-await-restart.marker
exec 3>&-
echo "PASS: real dispenser crafts, native item identity, default restart, actual Rune/Storm opt-in startup and saved Storm charge restart"
echo "NOT VERIFIED: connected-player permissions, claim integrations, arbitrary hopper networks, in-game GUI, client textures"
