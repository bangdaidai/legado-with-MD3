# WorkBuddy 服务商与定时任务

参考 `joestar817/legado_NG`（2026-12-24「新增定时任务框架与 WorkBuddy 多账号自动领取积分」）移植并按本仓库架构重写。

## 分层与职责

- `domain/model/WorkBuddyModels.kt`、`domain/gateway/WorkBuddyGateway.kt`：账号、凭据、积分/签到、模型目录的领域契约，不暴露令牌存储实现。
- `data/repository/workbuddy/`：Android Keystore AES-GCM + `noBackupFilesDir` AtomicFile 加密账号存储、CLI OAuth 登录与令牌刷新、模型目录与积分/签到解析。兼容原单账号 JSON 与多账号列表；按服务端 UID + 企业范围合并账号，不按昵称合并。
- `data/repository/ai/WorkBuddyChatHandler.kt`：`AiProtocol.WORKBUDDY_CHAT` 协议处理器，聊天与流式调用动态获取 WorkBuddy 凭据，401 时刷新一次后重试；模型目录来自账号实时接口。
- `feature/workbuddy/`：WorkBuddy 账号管理、积分余额、每日签到与模型目录同步的 Compose/MVI 页面。登录后自动注册 `workbuddy` 服务商并导入模型。
- `help/tasks/`：每日策略（时间、补执行、去重、限次、重试、时区）、AtomicFile 状态持久化、JobScheduler 单周期任务 + 最早重试一次性任务，以及 `ScheduledTaskJobService`。
- `help/ai/WorkBuddyScheduledTasks.kt`：每个已登录个人账号注册独立签到任务，任务授权绑定注册账号，退出账号即撤销授权；领取前必须先查服务端当天状态，禁止直接重放签到 POST。
- `feature/scheduledtasks/`：定时任务列表、详情、时间选择与后台状态引导的 Compose/MVI 页面。

## 入口

- AI 设置 → WorkBuddy（账号、积分签到、模型刷新）
- 我的 → 定时任务（开关、执行时间、补执行、失败重试、立即执行、全部执行、后台运行设置）

## 行为约束与已知限制

- WorkBuddy 凭据保存在设备本地加密文件，不随备份迁移；任务历史仅保存脱敏的执行结果，不含 token、cookie 或积分字段。
- 定时任务使用 JobScheduler，不使用常驻服务、精确闹钟权限或电池白名单自动申请；Doze 与厂商后台限制可能推迟执行。
- 导入模型目录时保留既有模型与用户已选默认模型，不自动删除服务端下架的旧模型。
- 后台签到完成后，WorkBuddy 页面在下次进入或下拉刷新时重查对应账号积分与签到状态。
