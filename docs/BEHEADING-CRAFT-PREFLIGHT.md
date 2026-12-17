# Sword of Beheading — controlled crafting prerequisite

**Status: native test-only; not registered or craftable in production.**

The core Slimefun public references specify one **Iron Sword** output from an
**Enhanced Crafting Table**, consuming **two Emeralds, two Magical Lump II,
and one Blaze Rod**. The public material lists do not establish the exact
3×3 coordinates. Until the original recipe grid is verified from a reliable
guide image or owner client, Slimeworks uses an *independently chosen
provisional pattern* **only** in the disposable native test fixture:

| Emerald | empty | Emerald |
| --- | --- | --- |
| native Magical Lump II | empty | native Magical Lump II |
| empty | Blaze Rod | empty |

The output is a registered disposable sword with the approved owner mapping:
\`slimeworks:sword_of_beheading\`, \`minecraft:iron_sword\`, custom model
\`2200048\`, \`assets/slimeworks/items/sword_of_beheading.json\`. The
Beheading II effect cannot be represented by a vanilla enchantment; never
replace it with an arbitrary vanilla enchantment or treat an icon as an
authoritative Slimeworks identity.

The production \`SlimeworksItems.register()\`, normal
\`EnhancedCraftingListener\`, and installed guide **do not include** the
Sword. Only the native fixture late-registers its test template and calls
\`EnhancedCraftingListener.forBeheadingCraftValidation\` to exercise the
existing nine-slot transaction.

Native test requirements: exact genuine Lump II identity (not vanilla
nuggets, model-only duplicates or future schema), plain Emerald and Blaze
Rod, empty-cell enforcement, one sword per craft, same-event exhausted-grid
replay, full routed Output Chest with zero debit, two valid routed crafts with
exact inventory conservation and absence of any default recipe. The
normal second boot also checks that the test-only sword is unregistered.

**Activation remains blocked** until a connected-player test proves the
same fatal-hit weapon as the Paper damage/death bridge, including its final
durability and event ordering, and until the exact historical recipe pattern
and resource-pack rights are reviewed. Player heads, Piglin/ExtraHeads
extensions, Folia and production TPS are not verified. No automated
Legacy item migration is included.

Gameplay sources:
- https://github.com/Slimefun/Slimefun4/wiki/Sword-of-Beheading
- https://slimefun.page/item/38-sword-of-beheading
