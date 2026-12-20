# Slimefun Legacy coexistence preview

Use a staging copy with a new empty test world, separate databases, no production economy or inventory sync, and a restorable backup. This branch tests multiblock recognition only. Never replace a running Slimeworks installation containing registered items or blocks with this preview. Rebar still runs server-wide.

1. Use the matching Legacy build with the disabled-world multiblock fix. Stop the server and set the **top-level** switch in `plugins/Slimefun/world-settings/Slimeworks_Test.yml` to `enabled: false`. Preserve any other settings. Start Legacy and check the console for `Slimefun world disabled: Slimeworks_Test` followed by the world UUID. If absent, stop here.
2. Stop the staging server. Install Rebar 0.47.0-26.3 and this Slimeworks branch on Paper 26.3. Set the following in `plugins/Slimeworks/config.yml`, replacing the placeholder with the UUID from the Legacy log.

   ```yaml
   coexistence:
     enabled: true
     world: Slimeworks_Test
     world-uuid: '<full world UUID>'
   ```

3. Restart fully. Expect a read-only table preview message. Give only testers `slimeworks.coexistence.preview` in that world. Slimeworks refuses unrestricted startup when Slimefun is present. Preview requires the patched, running Legacy service. Each eligible click must still pass the live disabled-world check.
4. Put a crafting table directly above an unlocked dispenser. Fill its top row with stone, bowl, stone and its middle row with three stone. Leave the bottom row empty. Use ordinary vanilla materials. Sneak and right-click the table with an empty main hand. Expect a Gold Pan READY message. The vanilla GUI may open. Verify all counts and metadata remain unchanged after repeated clicks and a restart.
5. Repeat with a renamed bowl (mismatch), no permission, a protected interaction, another world, and a different UUID (no preview for the last four). Verify ordinary Legacy crafting still works in an enabled world using disposable inputs. Check MSPT under representative load with and without Rebar.

No guide, native Slimeworks items, outputs, machine ticks, or inventory writes are enabled in this mode. Legacy's world switch and multiblock guard do not unload Legacy or independently scheduled addons. Keep world travel restricted. Before real crafting, verify inventory separation, portals, death and respawn, ender chests, backpacks, shops, cargo, addon listeners, Doctor, global recipes, protection integration and restart recovery.

To revert, stop the server, remove the preview JAR, and restore the previous world settings before restarting. Do not use plugin hot reload.
