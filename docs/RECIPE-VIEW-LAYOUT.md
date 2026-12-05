# Slimeworks recipe-view layout contract (all future styles)

Every playable or explanatory recipe is displayed with the same 6-row × 9-column Rebar GUI. It is a **presentation contract**, separate from recipe-registration and machine execution. Gold Pan is the sole implemented crafted item in this milestone; the extra result slots are **not** real drops.

## Fixed grid

Legend: B = Back, Q = Search, F = neutral Rebar header glass, L = input label, H = output label, G = green glass border, a–i = ordered input slots, A = processing arrow, S = clickable crafting station or machine explanation, I = recipe instructions, 1–9 = output-grid slots.

```text
  F B L F F F H Q F     ← Back 2nd from left; Search 2nd from right
  G G G G G . . . .
  G a b c G . 1 2 3
  G d e f G A 4 5 6     ← processing arrow immediately left of output grid
  G g h i G . 7 8 9
  G G G G G . . S I     ← station left of bottom-right instructions
```

The input grid is lowered one row. The right panel contains **nine possible output positions (3 × 3)**, **not 9 × 9 = 81 slots**. The primary result is always centered in position **5**. Secondary results populate nearby slots in this stable order: **2, 4, 6, 8, 1, 3, 7, 9**. Empty output locations display neutral gray stained-glass panes named “Possible output” and never cause gameplay item production. Input-side required empty slots use lighter glass distinct from the green border.

The five supported **preview** styles are SHAPED, SHAPELESS, MULTIBLOCK, MACHINE_PROCESSING, SPECIAL. The data model requires 1–9 valid input positions and 1–9 output items; the renderer defensively clones ItemStacks and enforces an identical arrangement. A future machine must separately implement and validate its actual gameplay logic and persistence; a recipe preview does not register an item.

Rebar native Back and Search buttons are the **second** and **eighth** top-row slots, matching the normal Rebar guide header (not the two corners) and keep their normal navigation behavior. The crafting station is clickable when it has its own page. The Gold Pan result remains at the center of the output grid; right clicking the Crafting Table **above** its Dispenser performs the actual craft.

### Verification gates

- Java unit tests ensure all coordinates, 3×3 inputs, 3×3 outputs, and nine distinct placeholders are consistent and remain within the 6×9 window.
- Native server tests build this GUI on real Paper/Rebar with 1, 3 and 9 synthetic output icons for each preview style. These synthetic items are never registered as recipes.
- Actual rendered pixels, tooltip compatibility and Back/Search click history must still be checked by a connected Minecraft client on the owner’s server.
