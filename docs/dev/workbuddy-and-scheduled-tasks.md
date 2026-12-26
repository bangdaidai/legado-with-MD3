# AI 服务商与定时任务（legado_NG 复刻）

参考 `joestar817/legado_NG` 最新 AI 服务商与定时任务更新，按本仓库 Feature-first、UDF、Gateway 与 Compose 约束重写。

## 分层与职责

- `domain/model/WorkBuddyModels.kt`、`OpenAiAccountModels.kt`、`AiBalanceModels.kt`、`AiProviderCatalog.kt`：账号、凭据、订阅用量、余额与服务商目录的纯领域模型；令牌不进入领域持久化。
- `domain/gateway/`： `WorkBuddyGateway`、`OpenAiAccountGateway`、`AiBalanceGateway` 为 UI 与协议处理器的唯一业务入口。
- `data/repository/aiaccount/EncryptedAccountFile.kt`：Android Keystore AES-GCM 加密的 `noBackupFilesDir` AtomicFile，WorkBuddy 与 ChatGPT/Codex 账号共用。
- `data/repository/workbuddy/`：WorkBuddy CLI OAuth 登录、令牌刷新、多账号合并、模型目录与积分/签到解析。
- `data/repository/openaiaccount/`：官方 Sign in with ChatGPT（PKCE + 127.0.0.1 回环 + JWKS RS256 身份校验）与 Codex 订阅登录、token 刷新/撤销、模型目录与用量解析。
- `data/repository/ai/`：
  - `WorkBuddyChatHandler`、`OpenAiSubscriptionHandler`（ChatGPT/Codex）、`GeminiChatHandler`：新增协议处理器，动态注入凭据并支持 401 刷新重试。
  - `AiBalanceRepository`：DeepSeek、StepFun、SiliconFlow CN/EN、OpenRouter、Moonshot、Novita 官方余额端点与自定义 JSONPath（含减法表达式）。
- `help/tasks/`：每日策略、AtomicFile 持久化、JobScheduler 单周期任务 + 重试任务与 `ScheduledTaskJobService`。
- `help/ai/WorkBuddyScheduledTasks.kt`：每个已登录个人账号独立签到任务，领取前先查服务端状态，退出账号即撤销授权。

## 内置服务商覆盖

预设位于 `domain/model/AiModels.kt:AiProviderPresets`，对齐上游 17 家内置文本服务商：OpenAI Chat/Responses、ChatGPT 订阅、Codex 订阅、WorkBuddy、OpenCode Go、Gemini、Agnes AI、Anthropic、DeepSeek、硅基流动、OpenRouter、Xiaomi MiMo、商汤、阿里云百炼、火山引擎、月之暗面、智谱。Agnes 支持国际主/备双线路切换。

## 入口

- AI 设置 → WorkBuddy（账号、积分签到、模型刷新）
- AI 设置 → AI 服务商（ChatGPT/Codex 登录与用量、Agnes 线路、服务商余额）
- 我的 → 定时任务（开关、执行时间、补执行、失败重试、立即执行、后台运行设置）

## 行为约束与已知限制

- 凭据保存在设备本地加密文件，不随备份迁移；任务历史仅保存脱敏执行结果，不含 token、cookie 或积分字段。
- 定时任务使用 JobScheduler，不使用常驻服务、精确闹钟权限或电池白名单自动申请；Doze 与厂商后台限制可能推迟执行。
- 导入模型目录保留既有模型与用户已选默认模型，不自动删除服务端下架的旧模型。
- OAuth 登录依赖浏览器与 127.0.0.1 / localhost 回环回调；桌面浏览器拦截本地回环时需用户放行。
- 后台签到完成后，WorkBuddy 页面在下次进入或刷新时重查对应账号积分与签到状态。
