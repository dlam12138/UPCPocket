# UPC Pocket 实机截图说明（2.2.3）

本组 20 张截图采集于 Android 16（API 36）模拟器 `upcpocket_api36`（原始分辨率 `1080×2400 / 420 dpi`，经 Pillow `LANCZOS` 等比缩放并优化至 `540×1200` PNG，总计约 4.28 MiB）。构建变体为当前 `main` 分支的 `publicOssDebug`（`src/debug` 合成预览入口，不进入 Release）。

> [!NOTE]
> 所有需要登录或校内接口的页面均使用仅存于 `src/debug` 的内存/本地合成演示数据，不包含真实学号、账号密码、Cookie、令牌、个人消费、课程或宿舍信息，也未向学校服务发起网络请求。免登录离线功能（公开培养方案、2026–2027 校历、校园通讯录）直接渲染随包提供的公开资产。

## 四套界面风格对比（首页，浅色 / 深色）

| 文件 | 界面风格（`UiStyle`） | 模式 | 配色预设 | 数据来源 |
| --- | --- | --- | --- | --- |
| `theme-upc-light.png` | 石油大学（`UPC`） | 浅色 | `UPC_BLUE` | `ReadmeShowcaseActivity` 合成演示 |
| `theme-lody-glass-light.png` | 晶透玻璃（`LODY_GLASS`） | 浅色 | `BLUE` | `ReadmeShowcaseActivity` 合成演示 |
| `theme-comma-glass-light.png` | 液态玻璃（`COMMA_GLASS`） | 浅色 | `TEAL` | `ReadmeShowcaseActivity` 合成演示 |
| `theme-material3-light.png` | Material 3（`MATERIAL3`） | 浅色 | `PURPLE` | `ReadmeShowcaseActivity` 合成演示 |
| `theme-upc-dark.png` | 石油大学（`UPC`） | 深色 | `UPC_BLUE` | `ReadmeShowcaseActivity` 合成演示 |
| `theme-lody-glass-dark.png` | 晶透玻璃（`LODY_GLASS`） | 深色 | `BLUE` | `ReadmeShowcaseActivity` 合成演示 |
| `theme-comma-glass-dark.png` | 液态玻璃（`COMMA_GLASS`） | 深色 | `TEAL` | `ReadmeShowcaseActivity` 合成演示 |
| `theme-material3-dark.png` | Material 3（`MATERIAL3`） | 深色 | `PURPLE` | `ReadmeShowcaseActivity` 合成演示 |

## 核心功能截图（12 张）

| 文件 | 功能 | 界面风格 / 模式 / 预设 | 入口与数据来源 |
| --- | --- | --- | --- |
| `feature-timetable.png` | 周课表 | 晶透玻璃 · 浅色 · `BLUE` | `TimetablePreviewActivity`（`promo=true` 合成课表） |
| `feature-grades.png` | 成绩与学分 | 石油大学 · 浅色 · `UPC_BLUE` | `ReadmeShowcaseActivity`（`grades` 合成成绩） |
| `feature-assistant.png` | 小石子 AI 助手 | 晶透玻璃 · 深色 · `BLUE` | `AssistantPreviewActivity`（非个人合成对话与离线工具卡片） |
| `feature-curriculum.png` | 公开培养方案 | 液态玻璃 · 浅色 · `TEAL` | `ReadmeShowcaseActivity`（随包公开培养方案资产） |
| `feature-card.png` | 校园卡余额 | 石油大学 · 浅色 · `UPC_BLUE` | `CardBalancePreviewActivity`（本地合成快照、曲线与月汇总） |
| `feature-power.png` | 宿舍电量 | Material 3 · 浅色 · `BLUE` | `PowerPreviewActivity`（实际组件 + 合成双表读数与趋势） |
| `feature-classroom.png` | 空闲教室 | 液态玻璃 · 深色 · `TEAL` | `ClassroomPreviewActivity`（`promo=true` 合成教室） |
| `feature-library.png` | 图书馆座位 | Material 3 · 深色 · `PURPLE` | `LibrarySeatPreviewActivity`（`lib-area` 合成区域余位） |
| `feature-services.png` | 校园服务 | 晶透玻璃 · 浅色 · `BLUE` | `ReadmeShowcaseActivity`（合成服务目录） |
| `feature-calendar.png` | 原生校历 | 石油大学 · 深色 · `UPC_BLUE` | `ReadmeShowcaseActivity`（随包 2026–2027 校历资产） |
| `feature-directory.png` | 校园通讯录 | 液态玻璃 · 浅色 · `TEAL` | `ReadmeShowcaseActivity`（随包公开通讯录资产） |
| `feature-focus-todo.png` | 专注与日程待办 | Material 3 · 浅色 · `PURPLE` | `ReadmeShowcaseActivity`（实际 `FocusScreen` + 合成待办） |

## 说明

- 截图时启用了 SystemUI Demo Mode（固定 `09:41`、满电与 Wi-Fi），并已授予 Debug 包通知权限以避免系统权限弹窗遮挡专注页。
- 4 张浅色首页因模拟器当前时间为夜间，显示夜间头图并配合浅色状态栏图标以保证可读性。
- `feature-library.png` 保留了既有 `LibrarySeatPreviewPage` 的顶部「合成预览」提示条。
- 历史宣传图 [UPC-Pocket-2.2.1-promo.png](../../2.2.1/promo/UPC-Pocket-2.2.1-promo.png) 仍原样保留在仓库中。
