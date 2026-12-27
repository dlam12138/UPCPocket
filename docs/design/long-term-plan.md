# UPC Pocket 长期计划

## MyGo 前端备选

**待收集社区意见。** iOS 端已有独立仓库维护，详见 [UPCPocket-iOS](https://github.com/UPC-Open-Dev/UPCPocket-iOS)。MyGo 仅作为应用内界面的备选；若评估跨端共用界面，可先用单页原型验证与 Kotlin 的桥接、真机体验和维护成本。 [MyGo 移动端文档](https://github.com/egoist/mygo/blob/v0.10.0/docs/mobile/README.md)

校园接口、业务规则和数据层沿用 Kotlin，双端需要复用的逻辑可逐步抽到 Kotlin Multiplatform。桌面小组件、通知、打包和发布按平台适配。

## 桌面小组件玻璃质感

**长期项目。** 2.0.8 的半透明渐变与固定磨砂候选均已试装，通透感和边缘光影与参考图仍有差距。 [Issue #6](https://github.com/dlam12138/UPCPocket/issues/6) · [2.0.8 试装记录](../releases/2.0.8-development.md#固定磨砂材质)

后续以真机桌面对照为验收依据，重点检查通透感、磨砂层次和文字可读性。

## 应用内更新检查与弹窗优化

**2026-12-01 已决策，待实现。** 调整为每次打开应用时检查是否有新版本，更新弹窗提供「下载」与「直到下一个版本更新再提醒」两个选项；现行信任链与系统确认安装流程不变。 [应用内更新待实现优化](../updates/README.md#待实现优化2026-12-01-用户决策未实现)

## 首页、校园卡与全局交互优化

**2026-12-01 已决策，待实现。** 删除首页时段状态胶囊与校园账户卡片底图水印图标，为诗句增加开关，优化首页多课时时间轴连接线；设置中新增「首页设置」汇总页及各首页模块显隐开关（注意与服务页「固定到首页」联动避免冲突）；进入校园卡余额页时自动刷新一次余额并保留手动刷新入口；参考 `dlam12138` GitHub Star List 中的前端设计项目优化全局点击与切换动效。 [详细记录](2026-11-30-home-and-card-balance-redesign.md#7-后续优化记录2026-12-01-用户反馈待实现)

## 内置衬线字体包体压缩

**2026-12-27 登记，暂不实施。** 当前内置衬线字体 `core/designsystem/src/main/res/font/upc_serif_sc.ttf`（源自 Noto Serif SC，SIL OFL 1.1）收录 8,327 个码位 / 9,036 个字形（GB2312 一+二级 + 仓库字符 + 全符号与竖排），`wght` 轴 `400–700`，原始 `5.84 MiB`（6,122,408 字节），APK 内压缩约 `3.48 MiB`（3,647,940 字节）；主要体积由 `glyf`（`3.25 MiB`）与 `gvar`（`2.31 MiB`）构成。Android `res/font` 不直接支持 WOFF2，且上游字体无明显 hinting 冗余，后续如需瘦身只能通过裁剪字集或移除 `gvar` 实现（重新生成时须保留 SIL OFL 1.1 声明）。 [字体声明](../../core/designsystem/src/main/assets/third-party/noto-serif-sc/NOTICE.md) · [材质契约](../../API.md#界面材质)

| 方案 | 裁剪与字重策略 | 原始体积 | APK 内压缩体积 | 相比当前省下 | 权衡说明 |
| --- | --- | --- | --- | --- | --- |
| **方案 A（无损去冗余）** | 去掉竖排表（`vmtx`/`vhea`/`vert`/`vrt2`）与假名/西里尔等非中文符号，保留 GB2312 一+二级与可变 `400–700` | `~5.01 MiB` | `~3.08 MiB` | `~0.40 MiB` | 字集与四档真字重几乎无损 |
| **方案 B（推荐平衡）** | 保留 GB2312 一级 3,755 常用字 + 仓库/培养方案/校园全量字符（含实际命中的二级字）+ 拉丁/中文标点 + 去竖排冗余 + 可变 `400–700` | `~2.75 MiB` | `~1.7–1.8 MiB` | `~1.7–1.8 MiB` | 保留四档真字重，未收录生僻字回退系统字体 |
| **方案 C（极致小包）** | 同方案 B 字集，改单静态 `Regular 400`（去掉 `gvar`） | `~1.62 MiB` | `~0.98 MiB` | `~2.5 MiB` | 标题与加粗退化为系统伪粗体 |

## 课程评价 v1.1 体验与多学期优化

**2026-12-27 登记，暂未实施。** 在现有 `eval.upcpocket.cn` 与 `:feature:course-eval` 基础上规划三项迭代：1）修复 `import-seed` 切换 `is_current` 学期唯一约束冲突并支持按课程 `code` 回退复用，客户端授课记录按规范化课程名折叠多学期/换编号课程；2）纯六维打分（无文字且未命中风控）默认直发公开并支持本人修改重算，文字评价与风控记录继续先审后发，后台提供 `auto_approve_score_only` 总开关；3）评价界面新增**可选**「考核方式」（过程化考核 / 期末闭卷·开卷，评估是否附半开卷），**有已公开评价即展示**众数分布（不受 5 人评分门槛限制）。详见 [2026-12-27-course-eval-plan.md](2026-12-27-course-eval-plan.md#十已确认的下一阶段优化清单2026-12-27-登记暂未实施)。

## 校园通讯录搜索栏与留白整改

**2026-12-27 登记，暂未实施。** 基于真机截图与源码核对定位两处搜索态显示缺陷（后续一并排查 [CurriculumScreen.kt](../../feature/curriculum/src/main/kotlin/com/upcpocket/app/curriculum/CurriculumScreen.kt) 中同类 `CampusSearchDock` 场景）：

- **搜索框文字上半截被裁切**：[DirectoryScreen.kt](../../feature/directory/src/main/kotlin/com/upcpocket/app/directory/DirectoryScreen.kt) 与 [FacultyView.kt](../../feature/directory/src/main/kotlin/com/upcpocket/app/directory/FacultyView.kt) 在 `CampusSearchDock` 内使用带浮动 `label` 的 `GlassOutlinedTextField`，但槽位高固定 `56.dp` 且 [CampusSearchDock.kt](../../core/designsystem/src/main/kotlin/com/upcpocket/app/ui/components/CampusSearchDock.kt) 用 `Constraints.fixed(width, origin.height)` 锁死高度，浮动标签占用顶部空间导致输入文字上移裁切。整改方向：改为无浮动顶栏的紧凑搜索框或使用 `placeholder`（参照 [ServicesScreen.kt](../../app/src/main/java/com/upcpocket/app/ui/services/ServicesScreen.kt) 的 `TopBarSearchField`），并同步核对 [DirectoryBackTest.kt](../../feature/directory/src/test/kotlin/com/upcpocket/app/directory/DirectoryBackTest.kt) 的输入框语义断言。
- **搜索态分段栏下方大块空白**：搜索框吸附进顶栏后，[DirectoryScreen.kt](../../feature/directory/src/main/kotlin/com/upcpocket/app/directory/DirectoryScreen.kt) 与 [FacultyView.kt](../../feature/directory/src/main/kotlin/com/upcpocket/app/directory/FacultyView.kt) 中原 `56.dp + vertical 6.dp`（共 `68.dp`）的 `campusSearchSlot` 占位未折叠，在「办公单位 / 教师名录」分段栏与下方「范围」选择器之间形成明显空白断层。整改方向：`campusSearchSlot` 仅在静止态更新 `origin`、编辑态随 `progress` 平滑折叠占位高度（避免 `origin.height == 0` 造成输入框隐藏）。
