# Slimeworks metal-processing progression (native core)

Reference behavior: public Slimefun4 wiki's Getting Started, Dusts, Ore Washer and Smeltery pages. This is an **original implementation of observed game mechanics**, not copied code.

## Processing order

```text
Gold Pan + Gravel
      ↓
  Sifted Ore
      ↓  RIGHT-CLICK wooden Fence in Ore Washer
  One random Dust (9 equally likely)
      ↓  RIGHT-CLICK Nether Brick Fence of lit Smeltery
  One corresponding Ingot
      ↓
  Alloys: Solder, Bronze, Brass, Duralumin, Billon, Aluminum Brass, Aluminum Bronze, Corinthian Bronze, Steel and Damascus Steel; future advanced machines
```

The owner’s corrected `SlimeworksResourcepack.zip` already contains the nine dust item definitions and metal ingot models. The server uses **native Rebar/PDC item identity** instead of trusting model-only lookalikes.

| Washer result (1/9 each) | Smeltery result |
| --- | --- |
| `slimeworks:iron_dust` | Vanilla Iron Ingot |
| `slimeworks:gold_dust` | `slimeworks:gold_4k` |
| `slimeworks:copper_dust` | `slimeworks:copper_ingot` |
| `slimeworks:tin_dust` | `slimeworks:tin_ingot` |
| `slimeworks:silver_dust` | `slimeworks:silver_ingot` |
| `slimeworks:aluminum_dust` | `slimeworks:aluminum_ingot` |
| `slimeworks:lead_dust` | `slimeworks:lead_ingot` |
| `slimeworks:zinc_dust` | `slimeworks:zinc_ingot` |
| `slimeworks:magnesium_dust` | `slimeworks:magnesium_ingot` |

## Machine structures

**Ore Washer**: Cauldron (bottom), wooden Fence (middle), Dispenser (top). Place real Sifted Ore in the top Dispenser and right-click the Fence. Generates only one random dust per click. A native Output Chest next to the Dispenser captures the result when it has room.

**Smeltery**: Dispenser with two Nether Bricks on opposite sides, Nether Brick Fence above, normal fire below. Place an authentic Metal Dust in the Dispenser and right-click the top Fence. Converts one Dust into one corresponding ingot. Alloys (any slots): 1 Lead Dust + 1 Tin Dust + 1 Lead Ingot → 1 native Solder Ingot; 1 Copper Dust + 1 Tin Dust + 1 native Copper Ingot → 1 native Bronze Ingot. 1 Copper Dust + 1 Zinc Dust + 1 native Copper Ingot → 1 native Brass Ingot. 1 Aluminum Dust + 1 Copper Dust + 1 native Aluminum Ingot → 1 native Duralumin Ingot. 1 Silver Dust + 1 Copper Dust + 1 native Silver Ingot → 1 native Billon Ingot. 1 Aluminum Dust + 1 native Brass Ingot + 1 native Aluminum Ingot → 1 native Aluminum Brass Ingot. 1 Aluminum Dust + 1 native Bronze Ingot + 1 native Aluminum Ingot → 1 native Aluminum Bronze Ingot. 1 Silver Dust + 1 Gold Dust + 1 Copper Dust + 1 native Bronze Ingot → 1 native Corinthian Bronze Ingot. Complete recipes are attempted in the order Solder, Bronze, Brass, Duralumin, Billon, Aluminum Brass, Aluminum Bronze, Corinthian Bronze, Damascus Steel, Steel, Raw Carbonado, then ordinary dust smelting. Incomplete recipes may fall through. A blocked complete alloy consumes nothing. Steel uses Iron Dust, Carbon and plain Iron Ingot; Damascus Steel requires those three ingredients plus one native Steel Ingot. Damascus precedes Steel so a complete advanced recipe is not swallowed by its subset. Other alloys remain planned. Future parity work covers the chance of fire going out.

## Performance / anti-duplication model

Each click inspects the 9 Dispenser slots and at most four adjacent, already-loaded blocks. If a native Output Chest exists, its 27 slots are preflighted. One recipe's full input requirements are consumed and one result inserted in the same synchronous server-thread call. A full destination **blocks without consuming input**; all inputs use exact PDC-aware ItemStack similarity. Bukkit does not have atomic two-inventory commits: failures trigger best-effort rollback and explicit logging. No tick scans, global searches, background timers, chunk loading or per-player automation is added.

Native integration tests cover all nine outcomes, compatibility of core item IDs, full/invalid inventories, fake models and Output Chest routing. These are not substitutes for a logged-in player's interaction with claim-protection plugins.

Sources:
- https://github.com/Slimefun/Slimefun4/wiki/Getting-Started
- https://github.com/Slimefun/Slimefun4/wiki/Dusts
- https://github.com/Slimefun/Slimefun4/wiki/Ore-Washer
- https://github.com/Slimefun/Slimefun4/wiki/Smeltery
- https://github.com/Slimefun/Slimefun4/wiki/Ingots

**Status:** The new code passed [GitHub Actions run 47478427446](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47478427446) on commit `c94ec38e`, covering Java 25 tests, two native Paper/Rebar server boots, nine dust outcomes, nine ingot conversions, full/invalid inventories and Output Chest routing. It remains a **draft development candidate**, not a production release: real-player tests, permissions/claims, fire depletion, remaining alloys and other washer recipes remain to be completed. Salt exact-head CI passed on 47504814988; Solder native tests passed on 47510399108; Bronze native tests passed on 47515249452; Brass native tests passed on 47519868007; Duralumin exact-head CI passed on 47522313865; Billon native tests passed on 47525933217; Aluminum Brass exact-head CI passed on 47530931506.

Solder gameplay references: https://beyondhorizonsmc.com/wiki/items/solder_ingot and https://slimefun.page/item/78-solder-ingot. Only gameplay facts used; no external implementation code.

Bronze gameplay references: https://github.com/Slimefun/Slimefun4/wiki/Bronze-Ingot and https://slimefun.page/item/71-bronze-ingot. Owner mapping row 80 uses minecraft:brick and slimeworks:bronze_ingot. No external implementation code used.

Brass gameplay reference: https://beyondhorizonsmc.com/wiki/items/brass_ingot. Owner mapping row 83 uses minecraft:gold_ingot and slimeworks:brass_ingot.

Duralumin gameplay reference: https://github-wiki-see.page/m/Slimefun5/Slimefun5/wiki/Duralumin-Ingot. Owner mapping row 81 uses minecraft:iron_ingot and slimeworks:duralumin_ingot. No implementation copied.

Billon gameplay reference: https://github.com/Slimefun/Slimefun4/wiki/Billon-Ingot. Owner mapping row 82 uses minecraft:iron_ingot and slimeworks:billon_ingot. Gameplay facts only.

Aluminum Brass gameplay reference: https://github-wiki-see.page/m/Slimefun5/Slimefun5/wiki/Aluminum-Brass-Ingot. Available owner CSV index 84 specifies minecraft:gold_ingot and slimeworks:aluminum_brass_ingot. Gameplay facts only.

**Guide navigation:** the Smeltery links to the same Ingots and Alloys catalogs as Resources; the alloy catalog is in processing-priority order. Each individual recipe links back to the multiblock diagram. Recipe inputs retain their original item names with required quantities in tooltip lore. Guide-only change passed native CI 47536490789; connected-client verification remains pending.

Aluminum Bronze gameplay reference: https://github-wiki-see.page/m/Slimefun5/Slimefun5/wiki/Aluminum-Bronze-Ingot. Available owner CSV index 85 specifies minecraft:gold_ingot and slimeworks:aluminum_bronze_ingot. Gameplay facts only; exact-head CI passed on [47542231533](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47542231533).

Corinthian Bronze gameplay reference: https://github.com/Slimefun/Slimefun4/wiki/Corinthian-Bronze-Ingot. Available owner CSV index 86 specifies minecraft:gold_ingot and slimeworks:corinthian_bronze_ingot. Gameplay facts only; exact-head CI passed on [47548301045](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47548301045).

**Bounded alloy preflight:** incomplete candidates use a single read-only dispenser view and integer per-slot reservations rather than a fresh full transaction per candidate. Complete candidates still receive full transaction validation and capacity preflight. Exact-head CI passed on [47554417109](https://github.com/wickidcow/Rebar_Slimeworks/actions/runs/47554417109); no real-server profiling claim.

## Steel progression
- [ ] Smeltery: 1 native Iron Dust + 1 native Carbon + 1 plain Iron Ingot gives 1 native Steel Ingot.
- [ ] Compressor: 8 native Steel Ingots, including split stacks, gives 1 native Steel Plate. Reject vanilla Iron and model-only Steel, and preserve both inventories with a full Output Chest.
- [ ] Verify both guide entries and native resource-pack appearances.

Damascus Steel: owner mapping index 78 specifies minecraft:iron_ingot and slimeworks:damascus_steel_ingot. Recipe source https://github.com/Slimefun/Slimefun4/wiki/Damascus-Steel-Ingot (gameplay only). Native CI pending. The catalog follows processing priority, not material unlock order.

## Advanced alloys and gold refining
- A native Gold Ingot of 4–22 carat plus one Gold Dust produces the next purity; 24-carat is the maximum.
- Collect plain Steel between crafts, or use Output Chest routing. A Steel result left inside the Dispenser can satisfy Damascus Steel on the next click when the other ingredients remain.
- Hardened Metal: Damascus Steel, Duralumin, Compressed Carbon and Aluminum Bronze.
- Reinforced Alloy: Damascus Steel, Hardened Metal, Corinthian Bronze, Solder, Billon and 24-carat Gold.
- Reinforced Plate: 8 native Reinforced Alloy Ingots in Compressor.

## Remaining alloy and synthetic crystal progression
- Quartz Block -> Silicon; Iron Dust + Iron Ingot + Silicon -> Ferrosilicon.
- Iron Dust + Copper Dust + plain Iron Ingot -> Nickel; Iron Dust + Copper Dust + native Nickel -> Cobalt (Cobalt precedes Nickel if both complete).
- 24-carat Gold + Iron Dust -> Gilded Iron.
- Redstone + Redstone Block + Ferrosilicon + Hardened Metal -> Redstone Alloy.
- Aluminum Dust + Aluminum Ingot + Glass + Glass Pane + Lapis Lazuli -> Synthetic Sapphire; Aluminum Dust + Aluminum Ingot + Glass Pane + Synthetic Sapphire -> Synthetic Emerald.
All are shapeless Smeltery recipes with one of each ingredient and one native result. Vanilla-use parity for synthetic gems is not yet claimed.
