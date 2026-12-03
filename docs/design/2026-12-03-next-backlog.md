# 下一步待办清单（2026-12-03）

本文整理自截至 `2026-12-03` 仓库最新开放的 3 个 GitHub Issue（[#43](https://github.com/dlam12138/UPCPocket/issues/43)、[#44](https://github.com/dlam12138/UPCPocket/issues/44)、[#45](https://github.com/dlam12138/UPCPocket/issues/45)），基线为 `main@d078dd18`（已含 `2.1.2-preview.9` 全部改动），供后续按优先级逐项排期、认领与验收。

---

## 一、概览索引

| 来源 Issue | 提出者 | 主题 | 优先级 | 状态 |
| --- | --- | --- | :---: | :---: |
| [#43](https://github.com/dlam12138/UPCPocket/issues/43) | `SekioEmma` | 工程化改进跟踪：先补齐本地状态恢复与清理 | **P0 / 首轮** | 已实施并验证（待关闭 Issue） |
| [#44](https://github.com/dlam12138/UPCPocket/issues/44) | `Infinitemoonx` | `[Feature]` icon 颜色优化建议（贴合学校配色） | **视觉优化** | 待实施 |
| [#45](https://github.com/dlam12138/UPCPocket/issues/45) | `SekioEmma` | 工程化改进清单：构建验证、插件边界与数据兼容 | **P1–P3** | 已实施并验证（待关闭 Issue） |

---

## 二、明细待办清单

### 1. 本地状态恢复与账号清理补齐（来源：[#43](https://github.com/dlam12138/UPCPocket/issues/43)）

- [x] **图书馆禁用态下的统一账号清理兜底**
  - **问题**：当图书馆功能不可用/未激活时，统一账号清理仍应完成该模块的本机持久会话清理，并在清理未完成时保留重试状态，避免残留会话导致跨账号或清理阻断漏网。
  - **涉及入口**：[`AppGraph.kt`](../../app/src/main/java/com/upcpocket/app/core/AppGraph.kt)
  - **验收要点**：可用本机测试数据构造图书馆插件缺失/不可用与清理失败场景，验证持久会话清净且失败态持续保留重试标志。

- [x] **专注计时恢复与防重复结算**
  - **问题**：专注历史记录已经结算时，残留的计时快照应立即作废；重复结算须保留首次写入的时长与完成状态，同时保证正常进行中的计时仍可完整恢复。
  - **涉及入口**：[`PomodoroEngine.kt`](../../feature/focus/src/main/kotlin/com/upcpocket/app/focus/PomodoroEngine.kt)
  - **验收要点**：补充已结算快照作废、重复结算幂等保留首次记录、进行中进程恢复三类单元测试。

---

### 2. 应用图标配色优化（来源：[#44](https://github.com/dlam12138/UPCPocket/issues/44)）

- [ ] **重新取色优化应用图标以贴合学校配色**
  - **问题**：当前应用 icon 配色与学校主题视觉（中国石油大学（华东）配色体系）不够贴合。
  - **期望方向**：参考 Issue #44 中的取色示意，重新校准应用图标主色与层次，并同步检查：
    - Android 自适应启动图标（前景/背景与单色图标资源）；
    - README / 文档用矢量图标 [`docs/images/app-icon.svg`](../images/app-icon.svg)；
    - 浅色、深色桌面壁纸及不同启动器形状裁切下的清晰度与对比度。

---

### 3. 工程化改进清单（来源：[#45](https://github.com/dlam12138/UPCPocket/issues/45)）

#### P1 · 优先处理

- [x] **建立 PR 自动验证门禁**
  - **现状**：现有 [`.github/workflows/dependency-graph.yml`](../../.github/workflows/dependency-graph.yml) 仅提交依赖图，不执行构建与测试校验。
  - **目标**：新增 [`.github/workflows/pr-verify.yml`](../../.github/workflows/pr-verify.yml) 自动运行 `checkModuleBoundaries`、Debug 构建与相关单元测试；已修复宿主导航既有 Lint 报错并将 Lint 纳入必过检查。

- [x] **让插件故障隔离覆盖实例构造与恢复**
  - **问题**：注册时读取实例上的描述符会提前构造插件，绕开运行时的工厂保护；恢复失败也仅写日志，未明确失败后的入口与能力降级状态。
  - **目标**：将插件描述符与实例构造解耦，补齐运行时故障隔离对构造和恢复阶段的覆盖，并明确失败后 UI 入口与业务能力的可用边界。
  - **涉及入口**：[`AppGraph.kt`](../../app/src/main/java/com/upcpocket/app/core/AppGraph.kt)、[`HostPluginCoordinator.kt`](../../app/src/main/java/com/upcpocket/app/core/HostPluginCoordinator.kt)、[`PluginRuntime.kt`](../../core/plugin-runtime/src/main/kotlin/com/upcpocket/app/plugin/runtime/PluginRuntime.kt)

- [x] **补齐发布准备脚本的产物检查**
  - **目标**：强化 [`tools/release_update.ps1`](../../tools/release_update.ps1)，自动拒绝 debug / test APK；设为 `latest` 时同步核对新版六附件与旧更新线路附件（遵循 [更新机制](../updates/README.md) 与 ADR 004），降低手工发版出错风险，并补充 [`tools/test_release_update.ps1`](../../tools/test_release_update.ps1) 验证用例。

#### P2 · 分模块改进

- [x] **收窄宿主消费的业务接口**
  - **目标**：以课表能力（[`TimetablePlugin.kt`](../../feature/timetable/src/main/kotlin/com/upcpocket/app/timetable/TimetablePlugin.kt)）为样板，将首页、页面与桌面组件所需的读取接口从具体 Service 中分离，降低宿主导航与业务实现间的耦合。

- [x] **把学分投影与缓存恢复状态收归成绩服务**
  - **问题**：当前学分投影按列表下标对齐原始成绩与页面展示列表，且成绩页与进度桥各自发起缓存恢复，可能把「读取中」误显为「暂无缓存」。
  - **目标**：统一由成绩服务发布缓存读取状态，并改用稳定的业务模型计算学分投影，消除下标对齐耦合与误判空态。
  - **涉及入口**：[`GradesService.kt`](../../feature/grades/src/main/kotlin/com/upcpocket/app/grades/GradesService.kt)、[`CurriculumProgressBridge.kt`](../../app/src/main/java/com/upcpocket/app/core/CurriculumProgressBridge.kt)

- [x] **保护持久化数据与离线资产的升级兼容**
  - **专注数据库**：已将导出的 Room v1 schema JSON 纳入版本控制，并补齐基于导出 schema 的旧库重建与无损打开验证测试（[`AppDatabase.kt`](../../feature/focus/src/main/kotlin/com/upcpocket/app/data/db/AppDatabase.kt)、[`FocusDatabaseSchemaTest.kt`](../../feature/focus/src/test/kotlin/com/upcpocket/app/data/db/FocusDatabaseSchemaTest.kt)）。
  - **培养方案资产**：使用稳定 `majorId` 并校验覆盖；生成脚本 [`build_curriculum_assets.py`](../../tools/curriculum/build_curriculum_assets.py) 先校验输入，再在临时目录生成并验证，全部通过后原子替换正式资产目录。

#### P3 · 日常维护

- [x] **集中公用构建配置并同步开发文档**
  - **目标**：将各模块重复的 SDK、JVM 与通用测试配置收敛至根 [`build.gradle.kts`](../../build.gradle.kts)；同步 [`docs/BUILD.md`](../BUILD.md) 中的实际工具链版本（AGP `9.5.3` / Gradle `9.9.2` / Kotlin `2.3.10`）与 [`ARCHITECTURE.md`](../../ARCHITECTURE.md) 中的模块清单（参照 [`settings.gradle.kts`](../../settings.gradle.kts)）。

---

## 三、推进原则

- 上述条目均设计为可独立验证与交付的小批次，优先推进 **#43 两项本地状态可靠性修复**、**#44 图标配色优化** 与 **#45 的 P1 项**；
- 涉及模块边界、持久化 schema、发布脚本或插件运行时契约的改动，遵循 [`AGENTS.md`](../../AGENTS.md) 与 [`CONTRIBUTING.md`](../../CONTRIBUTING.md) 执行最小必要验证并同步对应文档。
