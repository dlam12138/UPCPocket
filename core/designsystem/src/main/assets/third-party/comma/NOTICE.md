# Comma liquid glass attribution

The single-shape signed-distance, corner easing, normal, contour highlight and edge refraction in
`CommaGlassMaterial.kt` are adapted from `GlassSheet` (`SHARED_MATH` and
`buildSolidShader` and `buildShader`) in Comma's Android `LiquidGlass.kt`:
https://github.com/afk-surf/comma/blob/b403221fc9d90764606b9c0cbdaa1ec5946e4a16/clients/apps/android/app/src/main/java/surf/comma/android/ui/widget/LiquidGlass.kt

Upstream commit: b403221fc9d90764606b9c0cbdaa1ec5946e4a16.
License: GNU Affero General Public License version 3 only (AGPL-3.0-only).
The complete license is bundled in `assets/licenses/AGPL-3.0.txt`.
The Compose integration, color treatment and static fallback are adaptations.
