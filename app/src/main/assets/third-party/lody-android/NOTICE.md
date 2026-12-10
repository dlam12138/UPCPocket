# LodyAI/lody-android Liquid Glass source adaptation

Source repository: `https://github.com/LodyAI/lody-android`
Original adaptation pinned commit: `ead28b8d33bd47b739afb109adb8090352d6f0d3`
License: MIT (explicitly confirmed with the repository founder on 2026-12-06).

## Optical model & measured parameters credit

The iOS system "regular" liquid-glass optical parameters and tone/dispersion curves
used inside `LodyGlass.kt` and `LodyTabLens.kt` originate from `afk-surf/comma`
(licensed under `AGPL-3.0-only`, bundled in `assets/licenses/AGPL-3.0.txt`).

## Adapted files in UPC Pocket

Placed under `core/designsystem/src/main/kotlin/com/upcpocket/app/ui/components/lody/`
and `app/src/main/java/com/upcpocket/app/ui/nav/LodyBottomDock.kt`:

- `LodyGlass.kt` (from `designsystem/LodyGlass.kt`): AGSL shader, multi-scale GraphicsLayer
  downsample pyramid, `lodyBackdropSource`, `lodyGlass`, and `lodyGlassMark`. Adapted for
  UPC Pocket with optional custom wallpaper layer capture (`LocalLodyWallpaperLayer`),
  hardware-acceleration gating (`lodyGlassActive()`), and `RuntimeShader` `runCatching`
  guards for Robolectric test safety.
- `LodySurfaces.kt` (from `designsystem/LodySurfaces.kt` + `chat/PageHeaderFade.kt`):
  `lodyFloatingSurface`, `lodyFloatingCapsule`, `lodyFloatingSelection`, `lodyHeaderFade`,
  and `LodyGlassScaffold` mapped to Material 3 `MaterialTheme.colorScheme` tokens, using
  Compose standard `Modifier.shadow` on API 31–32 fallback.
- `LodyMotionAndPress.kt` (from `designsystem/LodyDimens.kt`, `designsystem/LodyControls.kt`,
  `designsystem/LodyTheme.kt`): `LodySpring`, `LodyMotion`, `LodyGlassPressState`,
  `lodyGlassPress`, `lodyTactilePress`, and `LodyPressIndication`.
- `LodyTabLens.kt` (from `designsystem/LodyTabLens.kt`): lifted clear lens (`LENS_SHADER`)
  with RGB dispersion, velocity stretch, and in-place glyph zoom.
- `LodyMenus.kt` (from `designsystem/LodyMenus.kt`): `LodyGlassDropdownMenu` with
  cross-window screen-position backdrop sampling, shadow-room clamping, and staggered
  compact-anchor droplet morphing.
- `LodyBottomDock.kt` (from `home/ChatListScreen.kt` `HomeBottomBar`): 4-tab floating
  capsule bottom dock with hold-and-drag lens selection, segment haptics, and
  reduced-motion handling.

## Campus assistant conversation interface

The native Compose conversation interface in `feature/campus-assistant` adapts the
interaction and presentation of `chat/ChatScreen.kt`, `chat/ChatTranscript.kt`,
`chat/TurnViews.kt`, and `home/ChatListScreen.kt` from the pinned commit. It also
reuses the existing surfaces adapted from `chat/PageHeaderFade.kt` above.
Its lightweight Markdown presentation is independently implemented with reference
to `chat/StreamingMarkdown.kt`, `chat/MarkdownRendering.kt`, and
`chat/MarkdownRepair.kt`; it does not include their JavaScript runtime or web renderer.

## Conversation update reference

Pinned commit: `3e5bc3345df9032d4670333743459c08ba44b540`

The conversation update references and adapts bottom following, disclosure anchors,
reply reveal and state motion from `app/src/main/kotlin/app/lody/android/chat/ChatScreen.kt`,
`ChatTranscript.kt`, `TranscriptEngine.kt`, and `TurnViews.kt` in the same directory at this commit. Local targets are
`feature/campus-assistant/src/main/kotlin/com/upcpocket/app/campusassistant/`
(`CampusAssistantPlugin.kt`, `AssistantTranscript.kt`, and `AssistantChrome.kt`).
Complete reply validation and the lightweight Kotlin Markdown parser are UPC Pocket
implementations. The MIT permission and disclaimer are included in `LICENSE`.

## Conversation behavior reference

Pinned commit: `482cdcd83dc43e7000a836a2568300d079c61aec`

UPC Pocket independently implements the composer layout and IME interaction,
waiting indicator, disclosure anchoring, transcript scrollbar, and reply actions
using Compose and its existing design system. The pinned Lody Android revision
serves as the interaction reference. The earlier adaptations retain their
MIT attribution and license text.
