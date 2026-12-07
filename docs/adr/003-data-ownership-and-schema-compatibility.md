# ADR 003：数据归属与持久化兼容

- 状态：Accepted（追溯既有实现）
- 记录日期：2026-11-16
- 依据：当前 Room 定义、各业务私有存储、M0–M4 与待办实施记录。

## 背景

工程从旧版演进，既有本机专注数据与旧 schema 需要保留；新课表、学校会话、余额、充值待查与本机待办拥有不同归属、生命周期和敏感程度。模块拆分不能变成删库或学校换号误删本机记录。

## 决策

业务模型与存储归所属 feature，platform 仅给基础加密/诊断等能力。focus 保持 Room `upcpocket.db` v1，包括停用课表兼容表结构；这些表没有当前课表业务读写路径。新只读课表属于 timetable，用独立账号绑定会话/周缓存，不回写旧表。

专注的历史结算只更新 `endedAt = 0` 的记录，首次结算结果和备注可独立保留。计时器在宿主恢复后串行处理阶段命令，每次快照写入成功后再发布新状态。恢复时丢弃指向已结算或已删除记录的旧快照。 [计时器](../../feature/focus/src/main/kotlin/com/upcpocket/app/focus/PomodoroEngine.kt)

todo 使用独立 `upcpocket-todo.db` v1；Room 任务和 revision 是事实来源，Alarm/通知是可重建副作用，旧动作按 taskId+revision 拒绝。学校账号换号/删除不清专注、待办、个人隐藏、主题或寝室配置。

学校凭据与需要持久化的业务会话/充值待查使用各自独立加密边界；余额和课表缓存当前为应用私有 noBackup JSON，未单独加密，不宣称所有数据均密文。流水列表为内存。个人缓存带归属/代次，只有完整成功结果写入，失败不冒充有效空数据。

文件名、schema/version、实体兼容、Keystore alias、DataStore 文件/键与已持久化系统标识均为兼容面。不得以清库、改名或重复打开同一 DataStore 文件绕开迁移。

## 备选与理由

本次对照分析：所有数据共用数据库会混淆清理范围；删除停用表可让源码更短但改变 Room 校验值；迁回旧课表表会混合历史负担与新只读模型；只靠内存通知状态无法恢复任务。按所有权隔离、保留旧 schema 和可重建提醒更适合现有用户数据。

## 影响与代价

需维护少量停用实体和多种存储形式，无法用一次全量清理替代业务失效。引入格式变化前须设计兼容/恢复并说明影响；备份边界和加密能力应与实际代码一致，不能用统一宣传语替代逐项事实。

## 证据与验证

[focus AppDatabase](../../feature/focus/src/main/kotlin/com/upcpocket/app/data/db/AppDatabase.kt)、[LegacyScheduleTables](../../feature/focus/src/main/kotlin/com/upcpocket/app/data/db/LegacyScheduleTables.kt)、[TodoDatabase](../../feature/todo/src/main/kotlin/com/upcpocket/app/todo/data/TodoDatabase.kt)、[TodoService](../../feature/todo/src/main/kotlin/com/upcpocket/app/todo/TodoService.kt)、[M2](../m2/README.md)、[PRIVACY](../PRIVACY.md)。验证按实际结构变更选择既有 schema/Repository 测试与必要保留数据安装；本轮只建文档，不迁移或清数据。

## 2.1.1 待办排序兼容

在 `upcpocket-todo.db` 中保留 v1 → v2 的可空截止迁移。v2 → v3 新增按任务 ID 存重要程度和手动位次的 `todo_task_order`，以及存排序模式和下一个位次的 `todo_order_state`。旧任务默认普通，排序模式默认日期。两条升级路径共用原任务表，保留 ID、内容、完成时间、截止与提醒字段。 [TodoDatabase](../../feature/todo/src/main/kotlin/com/upcpocket/app/todo/data/TodoDatabase.kt)

模式切换、纯重要程度修改和手动换位只写排序记录。手动换位在一个事务内完成，任务的提醒时刻、发送状态与 `revision` 保持原值。删除撤销快照携带任务和排序记录，恢复时同时写回。 [待办数据入口](../../feature/todo/src/main/kotlin/com/upcpocket/app/todo/data/TodoRepository.kt) · [2.1.1 验证](../design/2.1.1-update-plan.md#已合入的改动)

## 2.1.1 个人日程兼容

`upcpocket-todo.db` 的 v3 → v4 追加 `personal_schedules` 与时间索引。已发布的 v2 和历史 v1 继续沿原迁移链升级。旧任务的 ID、完成状态、截止、提醒、`revision` 和已有排序记录在迁移后保留。

个人日程用独立 ID 和版本保存标题、起止时点、可选地点及备注。表单按上海时间编辑，窗口按各视图的日期和时区求时段交集。账号清理保留本机日程。 [TodoDatabase](../../feature/todo/src/main/kotlin/com/upcpocket/app/todo/data/TodoDatabase.kt) · [2.1.1 计划](../design/2.1.1-update-plan.md#个人日程与今日安排)

## 2.1.1 成绩快照

`feature:grades` 将账号归属、学期索引、成功查询的学期明细和成功时间写入 `noBackupFilesDir/grades/` 下的版本化 Keystore 加密文件。完整空学期也可保存。部分学期查询失败时，快照记录失败状态，并沿用失败学期上一份完整结果及其时间。文件无法保存时，本次结果可在当前进程查看，页面提示重开后会读取上次保存的快照。统计和筛选由当前已加载的成绩在应用内派生。 [成绩存储](../../feature/grades/src/main/kotlin/com/upcpocket/app/grades/GradesFiles.kt)

## 校园卡余额采样与月度汇总

校园卡模块用独立的 `AtomicFile` 保存余额采样和月度收支聚合。余额采样来自成功写入的余额快照，升级后可从已归属当前账号的快照取得第一条采样。月度汇总由用户主动同步，各月按成功结果写入。两份文件均保存在应用的 `noBackupFilesDir`。 [改版设计](../design/2026-11-30-home-and-card-balance-redesign.md) · [数据字段与容量](../PRIVACY.md#校园卡原生流水)

读取时核对账号归属，写入前核对凭据和业务代次。删除账号、更换账号及手动清除余额缓存均通过既有清理门闩删除两份文件。余额插件不可用时，宿主仍能使用同一文件清理入口。 [余额存储](../../feature/card/src/main/kotlin/com/upcpocket/app/data/ecard/DirectCardBalance.kt)

## 唐岛湾寝室电量和空调电量

两种表计的输入、读数与按房间划分的查询历史保存在 power 模块的私有 `tangdaowan-power-history-v1.json` 中。升级时分别导入旧输入和最近一次成功读数。首页与桌面组件通过 `power-reading-v1.json` 读取最近一次成功快照。组件刷新为对应表计追加或更新采样，页面输入单独保存。

清除当前表计的输入与读数、清空当前房间的查询历史是两个独立操作。页面在本机清理成功后更新对应状态。 [数据字段与容量](../PRIVACY.md#查询会用到什么) · [双表存储](../../feature/power/src/main/kotlin/com/upcpocket/app/data/power/TangdaowanMeterHistory.kt)

## 2.2.1 学习进度与作业

惟真学堂在私有 `noBackupFilesDir/weizhen/` 保存课程快照与按账号归属的手动待办。同步有缺项时保留上次成功的数据，换号或删号清理课程快照。同一学校账号重新保存后可访问其手动待办。独立「作业清单」在 `noBackupFilesDir/learning-assignments-v1.json` 保存手动作业及可选官方链接，换号或删号后仍可用。两项功能使用原子写入，文件由 Android 应用沙箱保护，排除系统备份。 [惟真存储](../../feature/weizhen/src/main/kotlin/com/upcpocket/app/weizhen/WeizhenTodoRepository.kt) · [作业存储](../../feature/learning-platforms/src/main/kotlin/com/upcpocket/app/learning/LearningAssignmentStore.kt)
