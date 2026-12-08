# 2026-12-08 公开源码边界调整

本轮按开发团队声明移除校内在线接口与专有地图/平面图实现，保留可编译契约、本地缓存、账号清理与公开离线能力。需求及当前边界见 [README](../../README.md)、[ADR 011](../adr/011-public-source-closed-interfaces.md)；原学校协议研究文档及仅用于其实现的夹具已撤下。Git 历史与历史已验收 APK 保持原字节，本轮不发布应用版本。

## 变更范围

- Android：认证、校园卡、电量、教室、图书馆、课表/成绩/教务、石光、e站通固定失败；保留同账号本机历史缓存、组件、本地待办/专注、公开培养方案、通讯录和学习平台。移除地图/图纸资产与定位权限，保留路由停用页。
- 小石子：只使用本地校历、洗衣说明、公开通讯录；关闭的工具不读取身份、不解析业务能力、不发学校请求。外部模型配置与个人会话清理规则保留。
- 宿主：官方目录移除学校业务专用入口，关于页与 README 区分当前公开源码和历史正式版功能。Release 更新信任链、公钥、签名与历史下载工件未改变。
- 文档：同步 ARCHITECTURE、API、PRIVACY、M5 映射、Core 构建与许可来源，修复撤下文档的引用。保留第三方许可证和版权。

## 实际验证

- `checkModuleBoundaries` 实际执行通过；Android 源码使用 Core 0.4.1 编译通过。宿主集成的最终测试与打包结果见下表。
- 文档检查覆盖 478 份 Markdown，指向本轮撤下研究正文的链接为零；`git diff --check` 通过。历史归档保留原字节。
- 独立审查确认已停用模块的实际 HTTP 发送与 WebView 加载入口移除、认证器不读取凭据；宿主两份许可证精确合并、平台空链接过滤及历史/当前范围说明均已复核。
- 最终可复现指定端点/协议模式扫描覆盖 1,648 个现存跟踪及本轮新增文本文件，零匹配；排除 Git 历史、构建输出与无关未跟踪文件。模式集 SHA-256 为 `dc6a12210571a24f3bc4d69fc1cfc3c1c76f239f585a6cf54aada434d6b97a64`。这是指定模式检查，不是对全部可能接口的穷尽证明。
- 测试发现的图书馆账号门关闭路径已恢复先清理会话并递增代次，再报告会话失效；独立复核确认原门控、迟到发布与条件退出/替换会话屏障均保留。在线 helper 明确拒绝且不执行调用者传入的闭包。
- 最终 `:app:lintDebug` 通过（SARIF：0 errors、87 warnings）。其中 `ObsoleteLintCustomCheck` 表明现有 lifecycle lint.jar 的 API 兼容问题使 `UnsafeLifecycleWhenUsage` / `RepeatOnLifecycleWrongUsage` 两项规则未执行；本轮未扩大升级依赖，不能声称全部规则覆盖。
- 新 Debug APK 为 30,578,224 字节，SHA-256 `7674a50089658c5416623e1ab62b155440a43f9e022a447d64b5183de7a80cea`。检查 288 个解压条目，按同一模式集的 38 个主机/协议标记检查 UTF-8、UTF-16LE/BE，零匹配；校园地图和三份图纸资产均不存在。Debug 合并 manifest 无定位权限、已撤校园卡及石光夹具组件。此结论不包含 Release 或设备运行验收。
- APK 中 Core AGPL 许可为 34,523 字节、原上游 MIT 为 1,063 字节，与两个依赖 JAR 的相应文本逐字节一致。

所有本地测试只验证公开骨架及离线逻辑，不能代替真实学校验收。原始验证日志位于本机忽略目录 `.local/verification/public-source-20261208/`，不包含学校业务数据。

## Android 定向验证明细

最终补验退出码 0（`BUILD SUCCESSFUL`，44 项执行、993 项 up-to-date），`:app:assembleDebug`、`:app:testDebugUnitTest`、`:app:lintDebug` 及 card/power/library 定向复测通过。其余已通过模块不重复执行；最终 JUnit XML 合计 1,100 项、0 failures、0 errors、1 skipped，即 1,099 项通过。唯一跳过项是既有 `RealUpdateNetworkTest.downloadsPublishedV2ApkThroughFixedPrimarySource`。

| 模块 | 项数 | 跳过 | 最终证据 |
| --- | ---: | ---: | --- |
| `app` | 349 | 1 | EXECUTED |
| `core/upc-auth` | 10 | 0 | UP-TO-DATE |
| `feature/card` | 118 | 0 | EXECUTED |
| `feature/power` | 44 | 0 | EXECUTED |
| `feature/library` | 148 | 0 | EXECUTED |
| `feature/shiguang` | 37 | 0 | EXECUTED |
| `feature/service-portal` | 34 | 0 | EXECUTED |
| `feature/timetable` | 171 | 0 | EXECUTED |
| `feature/campus-assistant` | 30 | 0 | EXECUTED |
| `feature/weizhen` | 11 | 0 | EXECUTED |
| `feature/directory` | 17 | 0 | EXECUTED |
| `feature/learning-platforms` | 3 | 0 | EXECUTED |
| `feature/grades` | 65 | 0 | prior_coder_run_not_repeated |
| `feature/jwxt` | 3 | 0 | prior_coder_run_not_repeated |
| `feature/classroom` | 60 | 0 | prior_coder_run_not_repeated |

上表 `UP-TO-DATE` 代表沿用已存在的有效结果；此前 academic 组的 grades/jwxt/classroom 共 128 项不重复执行。本表不把任务解析或源码编译当成单测通过。

## 跨仓库交付

- Android：实现提交 `34bb6e2de7695dfb7e42f2d329ebceaece8323ce` 已推送 `dlam12138/UPCPocket` 的 `main`，远端跟踪提交与本地一致；本报告另补最终跨仓库验证结论。未跟踪的宣传素材、临时目录、崩溃日志和 Python 缓存未提交。
- UPC-MCP：`main` 已推送 `020c7603b80b5f66134206aaa6a83d16e3d8f0c0`（接口闭源主体提交为 `a19b0e4be135aca606dc0d2a9311e9f8ae2e563d`）。353 项 pytest、Ruff 及发布审计通过；审计 117 个文件无问题，指定接口扫描零命中。
- UPCPocketCore：已发布 [0.4.1](https://github.com/dlam12138/UPCPocketCore/releases/tag/v0.4.1)，源码提交 `d99f85177e849d02fa8b92d3f00f0637e805d3aa`，不可变 Maven 分发提交 `5eaf49d67d4d463144094b24e5321ea8f69c41f9`。JVM 与 iOS arm64 各 17 项测试通过，15 组发布产物及 586 项校验和通过；旧 0.4.0 工件未覆盖。独立查询确认 main 与 tag 的 [CI 23](https://github.com/dlam12138/UPCPocketCore/actions/runs/48020980570)、[CI 24](https://github.com/dlam12138/UPCPocketCore/actions/runs/48020980995) 均成功。
- iOS：闭源与声明改动位于 [PR #36](https://github.com/UPC-Open-Dev/UPCPocket-iOS/pull/36)，分支 `chore/agpl-notice-and-closed-source-interfaces`，最终提交 `95968d7beb30c8c476b80b7fb101274387f9b22c`。已固定净化 Core 0.4.1 与不可变 Maven SHA，并同步随包许可；未合并、未发布应用。独立查询确认该提交的 [CI 126](https://github.com/UPC-Open-Dev/UPCPocket-iOS/actions/runs/48024040065) 成功，Linux、Windows 和 macOS 均通过，包含 224 项 iPad 单元测试及 4 项离线界面/启动测试；最后 UI 步骤在原运行内完成，没有重跑。最终源码、Core Maven 工件、CI 的 XCFramework 和 IPA 二进制指定模式零匹配，随包 AGPL/MIT 文本与源码逐字节相同。未验证实体设备签名安装或真实校园环境。

Android 两个 Core JVM JAR 携带相同的 `META-INF/LICENSE` 与 `META-INF/UPCPocket-Android-MIT.txt`，已逐字节核对后仅为这两个精确路径配置 `pickFirsts`，同时保留 assets 中完整许可及原 MIT 上游版权；没有泛化排除许可证。

## 未验证与影响

- 未登录学校、未执行真实 CAS 或校内业务验收；没有向学校提交合成账号。未运行真实更新 APK 下载测试。
- 仅构建 Debug 用于本地集成，未重编或替换正式 Release APK，未进行设备安装和系统入口冒烟。本次没有 Android CI 或真机验收结论。
- 默认 WebView 历史 Cookie 清理会退出其他使用默认浏览资料的网站；惟真学堂独立浏览资料不受该清理影响。清理等待系统回调并核对结果，失败继续阻断账号清理。
- 当前分支和新 Core 工件移除了指定接口；历史 Git、旧标签、既有依赖版本和历史 Release 仍可能包含旧实现，未改写或撤回。
- 惟真学堂仅保留第三方平台 HTTPS 登录；学校 CAS 跳转与其子资源会被阻断，需 CAS 的登录未验证且不能由当前公开构建完成。

## 文档依据与维护

本轮实际查阅根及 app/core/feature、card/library/timetable 局部指令，ARCHITECTURE 的模块边界、账号及宿主章节，API 的认证/业务能力契约，CONTRIBUTING 的定向验证，BUILD 的工具链与依赖，PRIVACY 的账号、清理与出站规则，ADR 001–003、007，以及 M5 的入口映射、课表与组件设计、组件视觉。指令维护另查阅 Agent 手册、兼容记录和 2026-11-16 审计报告；权限调整读取固定版本 `android-permissions-security` 技能。所有历史文档修改均限于撤下接口内容/引用、标记历史与当前范围，不追认旧验收结论。

原字节归档 `docs/agent-native/legacy-agent-instructions-2026-11-16.md` 保持不变；其中已经撤下的研究文件路径仅代表当时指令，不是当前必读入口。

## 本轮文档变更清单

M 为更新当前边界或移除私有接口引用，D 为撤下闭源研究正文，A 为新增决策与交付记录。许可文本另更新 Core LICENSE 并新增 UPSTREAM-MIT-LICENSE。

| 状态 | 文件 |
| --- | --- |
| M | `API.md` |
| M | `ARCHITECTURE.md` |
| M | `README.md` |
| M | `UPC-Pocket-总体计划-v0.1.md` |
| M | `app/src/main/assets/third-party/upcpocket-core/NOTICE.md` |
| M | `core/AGENTS.md` |
| M | `docs/BUILD.md` |
| M | `docs/CHANGELOG.md` |
| M | `docs/PRIVACY.md` |
| M | `docs/README.md` |
| M | `docs/adr/007-offline-campus-navigation.md` |
| A | `docs/adr/011-public-source-closed-interfaces.md` |
| M | `docs/adr/README.md` |
| M | `docs/agent-native/agent-compatibility.md` |
| M | `docs/articles/03-protocols.md` |
| M | `docs/articles/04-offline-and-ui.md` |
| M | `docs/design/2.0.3-library-time-search.md` |
| M | `docs/design/2.0.4-chaoxing-library-parity.md` |
| M | `docs/design/2.1.0-update-plan.md` |
| M | `docs/design/2.1.1-update-plan.md` |
| M | `docs/design/2026-11-30-home-and-card-balance-redesign.md` |
| M | `docs/design/2026-12-01-jwxt-module-plan.md` |
| A | `docs/design/2026-12-08-public-source-boundary.md` |
| M | `docs/m3/README.md` |
| M | `docs/m3/验收记录.md` |
| M | `docs/m4/README.md` |
| M | `docs/m4/验收记录.md` |
| M | `docs/m5/2026-11-05-修改清单.md` |
| M | `docs/m5/2026-11-05-验收.md` |
| M | `docs/m5/2026-11-06-课表周响应分类.md` |
| M | `docs/m5/2026-11-06-课表诊断兼容验收.md` |
| M | `docs/m5/README.md` |
| D | `docs/m5/图书馆六入口.md` |
| M | `docs/releases/2.0.1.md` |
| M | `docs/releases/2.0.3-library-time-search.md` |
| M | `docs/releases/2.0.3-todo-home-dock.md` |
| M | `docs/releases/2.0.4-chaoxing-library-parity.md` |
| M | `docs/releases/2.0.5-development.md` |
| M | `docs/releases/2.0.5.md` |
| M | `docs/releases/2.0.6-card-recharge.md` |
| D | `docs/research/2026-11-14-auth-diagnostics-followup.md` |
| D | `docs/research/2026-11-14-login-verification.md` |
| D | `docs/research/2026-11-14-session-integration-autologin.md` |
| D | `docs/research/2026-12-01-upc-jwxt-protocol-research.md` |
| M | `docs/research/2026-12-08-xiaolian-laundry-research.md` |
| D | `docs/research/ezt-integration-plan-20261113.md` |
| D | `docs/research/native-card-history.md` |
| D | `docs/research/native-card-recharge.md` |
| D | `docs/research/shiguang-enrollment.md` |
| D | `docs/research/图书馆与空间预约六入口接口研究-20261103.md` |
| M | `docs/upc/official-entrypoints.json` |
| M | `docs/upc/官方入口.md` |
| M | `docs/统一账号与课表工程方案-v0.1.md` |
| M | `feature/AGENTS.md` |
| M | `feature/card/AGENTS.md` |
| M | `feature/library/AGENTS.md` |
| M | `feature/timetable/AGENTS.md` |
| M | `feature/timetable/src/test/resources/NOTICE.md` |
