# Kyant AndroidLiquidGlass 1.0.6 source port

Copyright 2025 Kyant. Licensed under the Apache License, Version 2.0.
The complete upstream license is included in the adjacent `LICENSE` file.
Every Kotlin file retains the copyright, license notice and its original source URL.

The four Kotlin files in the application's `ui/nav/kyant` package are derived directly from
[Kyant0/AndroidLiquidGlass tag 1.0.6](https://github.com/Kyant0/AndroidLiquidGlass/tree/1.0.6),
commit `896a94a3ade1cc1a940b92365f942a34971fecda`:

- `catalog/src/main/java/com/kyant/backdrop/catalog/components/LiquidBottomTabs.kt`
- `catalog/src/main/java/com/kyant/backdrop/catalog/components/LiquidBottomTab.kt`
- `catalog/src/main/java/com/kyant/backdrop/catalog/utils/DampedDragAnimation.kt`
- `catalog/src/main/java/com/kyant/backdrop/catalog/utils/DragGestureInspector.kt`

## Changes for UPC Pocket

- Relocated the Kotlin package to `com.upcpocket.app.ui.nav.kyant` and added explicit source/license headers.
- Renamed the controlled selection parameter to `selectedIndex` and added an explicit `darkTheme` input so the host can honor its in-app theme setting.
- Kept component-owned drag state and spring constants, while tightening the selected capsule to 40dp inside a 56dp offscreen-composited (`CompositingStrategy.Offscreen`) bar.
- Draw the panel using the Comma glass material; the resting selection sits behind the navigation icons. The lifted lens samples the page strip and the single composited dock row.
- Kept updated host selection/callback references and recreate geometry-dependent state when tab count, width or layout direction changes. Host selection changes do not echo into `onTabSelected`, which would otherwise restart a Pager navigation.
- When system motion is reduced, draw stationary selection slots with an alpha handoff and suppress lens deformation and panel movement; retain the existing drag selection handler.
- Hide the resting selection during lens lift and record the single icon row and panel for the overlay; provide a segment haptic when a real drag crosses a tab slot.
- Kept one icon row with accessible Tab semantics and a selectable group.
- Route ordinary taps through each tab's single `selectable` action. Commit a drag only when it starts within the selected capsule and crosses horizontal touch slop. A cancelled drag settles back to the host selection.
- Return without drawing for an empty tab collection. The host supplies bounded width, valid tabs, accessible labels, insets, the matching library dependencies and its API 31/32 fallback.

The remaining helper implementations retain their existing 1.0.6-derived behavior. The former lightweight-glass panel displacement, optical indicator and InteractiveHighlight helper were removed when that style was retired. This source port does not claim to implement an additional pointed droplet trail or to improve upstream performance.

## PR #9 comparison

[UPCPocket PR #9](https://github.com/dlam12138/UPCPocket/pull/9), inspected at
head `e5e534f15fb8d9b1fe41b9b3a89402b0af6c0d3c`, is a separate adaptation.
Its latest `LiquidBottomTabs` removes the hidden `tabsBackdrop` row and samples the page alone;
its helper also adds direct dragging and predictive settling. Those changes are not used here,
as the current liquid-glass variant uses its own drag behavior and samples the page strip and dock.

The application bundles this notice and the adjacent license as assets.
