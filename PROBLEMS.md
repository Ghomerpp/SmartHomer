# 项目问题与解决方案记录

> 记录本项目在开发、联调、部署过程中**正式讨论并确定解决方案**的问题。
> 后续新增问题继续追加到本文档。
>
> 登录鉴权后端链路详解（Redis 会话、Token 签发与校验）见 [LOGIN_AUTH_BACKEND.md](LOGIN_AUTH_BACKEND.md)。
> 房间设备配对码原理（设备 Token、24 小时配对码、生命周期）见 [ROOM_DEVICE_PAIRING.md](ROOM_DEVICE_PAIRING.md)。

## 状态说明

| 状态 | 含义 |
|------|------|
| 已实现 | 代码已经落地 |
| 待实现 | 方案已确认，代码尚未完成 |
| 环境待处理 | 需要人工配置或现场操作 |
| 已解决 | 排查完成或配置已完成 |
| 待规划 | 属于后续架构规划，暂不实现 |

---

## 问题 1：HA 里新加的设备不会自动进 device 表

**现象**：在 Home Assistant 中添加新设备后，`device` 表没有对应记录，模型无法通过名称或别名控制新设备。

**根因**：`device` 表被当成了设备白名单。实际应该是：HA 是设备事实来源，`device` 表只保存别名、房间、能力等增强信息。

**解决**：

- 新增 `DeviceSyncService`，调用 HA `GET /api/states` 拉取可控实体。
- 应用启动后同步一次，之后每 5 分钟定时轮询一次。
- 定时任务直接调用 Service，不绕 HTTP 接口。
- 提供手动同步接口 `POST /api/devices/sync`。
- 对话页增加“同步设备”按钮，调用手动同步接口并展示新增/更新/离线数量。
- 定时同步和手动同步共用同一套 `DeviceSyncService` 逻辑。
- 同步规则：
  - 新实体：insert 到 `device` 表。
  - 已有实体：更新 friendly_name、domain、capabilities。
  - 不覆盖用户手动维护的 `aliases`、`room`、`enabled`。
  - HA 中消失的实体：`available=0`，不物理删除。
  - HA 接口失败时直接跳过，不能把所有设备误标离线。
- 运行时兜底：`buildDeviceContext` 和 `resolveDevice` 同时合并 HA 实时实体，保证同步完成前新设备也能被控制。
- 表结构增加：
  - `available TINYINT DEFAULT 1`：HA 中是否存在（不是在线状态）。
  - `last_seen_at DATETIME(3)`：最后一次在 HA 中出现的时间。
- 已讨论过同步方式：长连接（WebSocket 事件订阅）实时性更好，但复杂度高；当前选择定时轮询，WebSocket 留到以后确实需要实时时再做。

**同步的锁**：

- 定时任务和手动按钮可能同时触发同步，如果两次同步同时执行，可能重复插入或互相覆盖。
- 使用 `AtomicBoolean` 的 `compareAndSet(false, true)` 做进程内互斥。
- 第一个调用拿到锁并执行；第二个调用 CAS 失败，直接返回 `skipped=true`，不阻塞、不排队。
- 在 `finally` 中 `set(false)` 释放锁，保证即使同步异常也能释放。
- 这是 JVM 进程内锁。以后多实例部署时，需要换成 Redis `SET NX EX` 之类的分布式锁。

**状态**：已实现。

---

## 问题 2：模型没有调用工具，却直接回复“已经打开/已经关闭”

**现象**：用户说“把客厅灯打开”，模型直接回复“已经调好了”，但设备实际没有执行，HA 状态也没有变化。

**根因**：模型没有遵守“必须调用工具”的提示词，产生了幻觉。仅靠 Prompt 约束不可靠。

**解决**：

- 在 `ChatServiceImpl` 中记录本轮是否真正执行过工具。
- 如果本轮没有执行工具，但模型回复中出现“已打开/已关闭/已调到/已设置”等成功声明，直接替换为安全提示：
  “抱歉，我还没有实际执行设备操作。请再试一次，或者确认设备是否在线。”
- 保留 `SYSTEM_PROMPT.md` 中“必须调用工具”的规则作为第一层约束。

**状态**：已实现。

---

## 问题 3：HA 对 unavailable 实体也返回成功，导致假成功

**现象**：客厅灯在 HA 里是 `unavailable`，执行 `light.turn_off` 时 HA 服务调用仍返回成功，工具误以为执行成功。

**根因**：HA 的服务调用返回成功不代表实体实际可用。

**解决**：

- `ControlLightTool` 在真正下发命令前，先调用 `GET /api/states/{entity_id}` 检查状态。
- 状态为 `unavailable` 或 `unknown` 时直接失败，提示“设备当前不在线，无法执行操作”。
- 不再仅依赖 HA 服务调用的返回值判断成功。

**状态**：已实现。

---

## 问题 4：模型编造不存在的设备

**现象**：HA 里只有客厅灯和宿舍灯，模型却回答“家里还有卧室灯、卧室台灯”。

**根因**：模型把 `SYSTEM_PROMPT.md` 里的设备示例当成了真实设备；缺少真实设备清单。

**解决**：

- 每轮对话把真实可控设备清单和实时状态注入上下文，明确告诉模型“必须以此为准，不要编造不存在的设备”。
- 后续优化：把设备清单改为 `query_devices` 工具按需查询，避免每轮注入 system 消息。

**状态**：已实现（设备清单注入）；工具化改造待实现。

---

## 问题 5：设备名称不一致，匹配失败

**现象**：

- 用户说“宿舍灯”，HA 实体名是“宿舍1”
- 用户说“客厅灯”，HA 实体名是“客厅主灯”

简单的包含匹配会失败。

**解决**：

- 使用 `device.aliases` 维护别名：`宿舍灯,宿舍的灯,宿舍1`、`客厅灯,客厅主灯,主灯`。
- `DeviceService` 优先查 `device` 表别名，未命中再回退 HA 实时实体。
- 后续增加名称归一化作为兜底：去掉“的”“灯”“灯泡”等通用词和末尾数字后再比较。
- 多个候选时仍然反问用户，不自动猜。

**状态**：别名匹配已实现；名称归一化待实现。

---

## 问题 6：直连 Yeelight 与 HA 架构冲突

**现象**：为了快速控制灯泡，曾实现过直连 Yeelight（TCP 55443）的适配器。这样每增加一个品牌就要写一套协议适配，HA 就失去意义。

**根因**：绕过 HA 做设备接入，破坏了“HA 作为统一网关”的架构。

**解决**：

- 删除 `YeelightClient`、`YeelightProperties` 及相关配置和测试。
- 所有设备统一通过 `HomeAssistantClient` 控制。
- 品牌差异全部交给 HA 集成处理。

**状态**：已实现。

---

## 问题 7：HA 集成指向旧 IP，灯泡换网络后不可用

**现象**：灯泡从 `192.168.132.19` 变成 `192.168.183.208` 后，HA 里的 Yeelight 集成仍指向旧地址，实体显示 `unavailable`。

**根因**：Yeelight 集成保存了灯泡 IP；灯泡 IP 变化后没有更新集成。

**解决**：

- 在路由器上为灯泡配置 DHCP 静态地址绑定（按 MAC 保留固定 IP）。
- 灯泡换网络或换 IP 后，在 HA 中重新配置 Yeelight 集成地址。
- 后续设备同步机制负责把新的实体 ID 同步到 `device` 表。

**状态**：环境待处理。

---

## 问题 8：手机能控制灯泡，但我们的系统不能

**现象**：Yeelight App 可以正常控制灯泡，但 HA 和我们的系统显示不可用。

**根因**：手机 App 通常走云端控制，不要求与灯泡在同一局域网；我们的系统走 HA 的局域网控制，必须满足：

- 电脑、HA、灯泡在同一局域网
- 灯泡开启“局域网控制 / LAN Control”
- HA 集成中的 IP 正确

**解决**：

- 确认手机、电脑、灯泡在同一 Wi-Fi 和网段。
- 在 Yeelight App 中确认“局域网控制”已开启。
- 确认 HA 集成地址与灯泡当前 IP 一致。
- 不建议为了绕过网络问题去接 Yeelight 云端 API，否则又回到按品牌适配的老路。

**状态**：环境待处理。

---

## 问题 9：设备 IP 不固定

**现象**：灯泡多次更换 IP，导致 HA 集成失效、控制失败。

**根因**：灯泡使用 DHCP 动态分配地址。

**解决**：

- 在路由器中为灯泡 MAC 配置 DHCP 静态地址绑定。
- 例如：MAC `58-B6-23-93-9E-6E` 固定到某一个局域网 IP。
- 这样路由器重启、灯泡重连后 IP 不变。

**状态**：环境待处理。

---

## 问题 10：长上下文管理缺失

**现象**：目前固定取最近 20 条消息，没有 token 预算、没有摘要、没有长期记忆。长对话会丢信息，短对话又可能浪费 token。

**解决方案**：

- 短期：按 token 预算保留最近 N 轮对话。
- 中期：超过阈值后生成滚动摘要，存到 `chat_session.summary` 或独立摘要表。
- 长期：使用 `user_memory` 表 + 向量检索召回用户偏好、事实和历史记忆。
- 工具结果只保留必要字段，避免塞回大段原始数据。
- 记忆按 `user_id` 隔离，不能跨用户检索。

**状态**：待实现。

---

## 问题 11：对话性能和 token 成本偏高

**现象**：

- 一次设备命令需要两次 DeepSeek 调用。
- 每次输入约 3k token，两次约 6k+。
- 没有 HA 状态缓存，一次命令可能需要 2-3 次 HA 请求。
- 当前不是真流式，用户要等整段生成完。
- 没有分阶段耗时和 token 埋点，优化缺少数据。

**解决方案**：

- 先加埋点：记录会话、设备上下文、LLM、工具、持久化各阶段耗时和 token 用量。
- 用 Redis 缓存 HA 状态，短 TTL，设备清单、名称解析、可用性检查共用。
- 设备清单改为 `query_devices` 工具，减少每轮 system token。
- 高频命令走 L0 规则层，减少 LLM 调用。
- 简单命令可考虑跳过第二次 LLM 调用，直接用工具结果回答。
- Spring AI 接入后改为真正的 token 流式输出。
- 远期用 Ollama 小模型处理简单意图，大模型只处理复杂情况。

**状态**：待实现。

---

## 问题 12：设备清单以 system 消息注入的设计问题

**现象**：当前每轮把设备清单拼成 system 消息，存在语义不合适、token 浪费、提示词注入风险、设备越多越臃肿的问题。

**根因**：system 消息应该放规则，不应该放易变的业务数据。

**解决方案**：

- 保留静态 `SYSTEM_PROMPT.md`。
- 新增 `query_devices` 工具，按需返回真实设备列表、房间、别名、在线状态。
- 修改提示词：设备信息以工具结果为准，不确定时先查工具，不要编造。
- `control_light` 找不到设备时，在错误结果中返回可用设备列表，让模型自行纠正或反问。
- 保留“未调用工具禁止声称成功”的代码拦截。

**状态**：暂缓（评估后认为不是当前优先级，先做 RAG）。

---

## 问题 13：Redis Stack 镜像拉取失败

**现象**：Docker Hub 域名解析失败，无法拉取 `redis/redis-stack-server`。

**解决**：

- 使用国内镜像源，例如 DaoCloud：
  ```bash
  docker pull docker.m.daocloud.io/redis/redis-stack-server:latest
  docker tag docker.m.daocloud.io/redis/redis-stack-server:latest redis/redis-stack-server:latest
  ```
- 启动容器后用 `redis-cli PING` 和 `MODULE LIST` 验证。

**状态**：已解决。

---

## 问题 14：IDEA 不识别 Maven 项目

**现象**：`.idea` 目录缺少 `modules.xml`、`misc.xml` 和 `.iml`，IDEA 把项目当成普通文件夹，没有 Maven 工具窗口。

**根因**：本地 IDE 项目配置不完整，与 `pom.xml` 本身无关。

**解决**：

- 重新打开 `D:\git\SmartHomer`，或对 `pom.xml` 执行 `Add as Maven Project`。
- Maven 配置：
  - Maven home：`D:\apache-maven-3.9.11`
  - User settings：`D:\apache-maven-3.9.11\conf\settings.xml`
  - Local repository：`D:\repo`
- 然后 `Reload All Maven Projects`。

**状态**：已解决。

---

## 问题 15：数据库里看不到最新 chat_message

**现象**：用户认为“把客厅灯打开”没有写进 `chat_message`，但实际数据库里存在。

**根因**：

- 数据库中保存的内容是“把客厅主灯打开”，多了一个“主”字，按“把客厅灯打开”做精确/LIKE 查询查不到。
- 也可能连到了其他 MySQL 实例或其他库。

**解决**：

- 确认连接信息：`Homer:3306`、数据库 `smart_home`、用户 `root`。
- 用 `ORDER BY id DESC` 或按 `session_id` 查询。
- 系统本身在调用大模型之前就会保存用户消息，不会因为后续失败而丢失。

**状态**：已解决。

---

## 问题 16：HA 长期访问令牌暴露在对话中

**现象**：HA Token 曾直接粘贴在对话里。

**解决**：

- Token 只放在 `application-local.yml`（已 gitignore），不要提交仓库。
- 建议在 HA 中删除旧令牌并重新创建，避免历史记录泄露。
- 后续接用户体系后，令牌应改为环境变量或密钥管理服务。

**状态**：环境待处理。

---

## 问题 17：Spring AI、RAG、Ollama 尚未接入

**现象**：当前大模型调用仍是手写 OkHttp 客户端；智谱 embedding、Redis 向量检索、Ollama 小模型、RAG 都还没有接入。

**解决方案**：

- Spring AI 1.0.1 作为统一 LLM 接入层。
- 智谱 `embedding-2` + Redis Stack 做设备/场景/记忆语义检索。
- Ollama 本地小模型做简单意图分流。
- 按切片推进：先 Spring AI + 真流式，再 RAG，再模型级联。

**状态**：待规划。

---

## 问题 18：GET /api/devices 调用没有设备列表

**现象**：调用 `GET /api/devices`，返回 `{"code":404,"message":"资源不存在"}`，看起来像接口没有反应。

**根因**：当时只实现了 `POST /api/devices/sync`，没有实现设备查询接口。404 被全局异常处理包装成了 HTTP 200 + body code 404。

**解决**：

- 新增 `GET /api/devices`。
- 返回本地 `device` 元数据 + HA 实时状态。
- `online` 由 HA 的 `state` 判断：`unavailable` / `unknown` 视为离线。
- `state` 返回 HA 当前状态，例如 `on`、`off`、`unavailable`。
- `synced=false` 表示该设备是 HA 实时发现的，还没有同步进数据库。
- 补充 `DeviceServiceImplTest`，覆盖在线、离线、未同步设备。

**状态**：已实现。

---

## 问题 19：同步后新设备看起来没有加入 device 表

**现象**：在 HA 添加卧室灯泡并点击“同步设备”，但在 `device` 表里没看到“卧室灯”，以为同步失败。

**根因**：

- 同步实际已经成功，日志显示 `added=1`，生成了 `light.192_168_33_19`。
- HA 里这个实体的 `friendly_name` 默认是 IP `192.168.33.19`，所以 `device` 表里的名字也是 IP，用户没有认出来。
- 新实体插入时 `aliases` 默认等于 `friendly_name`，没有“卧室灯”这个别名。

**解决**：

- 在 `device` 表给新实体补充 `room=卧室`、`aliases=卧室灯,卧室灯泡,卧室的灯,192.168.33.19`。
- 验证同步不会覆盖 `aliases`、`room`。
- 实际控制验证：关闭/打开卧室灯均调用 HA `light.192_168_33_19` 成功。
- 建议在 HA 里把实体重命名为“卧室灯”，后续同步会更新 `friendly_name`，别名保持不变。

**状态**：已解决。

---

## 问题 20：删除 device 行后重新同步，看起来没有入库

**现象**：手动删除 `device` 里的 id=4（卧室灯），再点“同步设备”，表里找不到 id=4，以为数据没有重新入库。

**根因**：

- 同步按 `(user_id, entity_id)` 判断设备是否存在；删除后下一次同步会重新 insert。
- 主键 id 是自增的，删除后不会复用，新行 id=5，不是 id=4。
- 每 5 分钟的定时同步可能在手动点击前已经重新插入，所以手动同步看到的是“已存在”，返回 `updated=3`，不是 `added=1`。
- 删除行会丢失用户维护的 `room`、`aliases`；重新插入时 `aliases` 默认等于 `friendly_name`，`room` 为 NULL。

**解决**：

- 用 `entity_id` 查询设备，不要只盯自增 id。
- 已重新插入 id=5，并补回 `room=卧室`、`aliases=卧室灯,卧室灯泡,卧室的灯,192.168.33.19`。
- 不建议删除 `device` 行：要停用设备用 `enabled=0`，要标记移除用 `available=0`。

**状态**：已解决（行为说明）。

---

## 问题 21：MySQL 和 Redis 双写，删除/索引失败后数据不一致

**现象**：知识库文档同时存在 MySQL（`knowledge_document`、`knowledge_chunk`）和 Redis（向量库）两处。直接先删 MySQL 再删 Redis，一旦 Redis 删除失败，就会留下“孤儿向量”：文档已经没了，但检索还能命中；上传时用 `@Async` 触发索引，进程重启后任务直接丢失，也没有重试。

**根因**：

- MySQL 事务管不到 Redis，跨存储没有原子提交。
- 进程内异步任务不持久化，重启即丢。
- 索引逻辑直接追加写入，失败重试会产生重复 chunk / 重复向量。

**解决**：

- 新增 `knowledge_task` 任务表，上传/删除/重建都在同一个 MySQL 事务里写 `document` + `task`，事务提交后 Worker 才能看到任务。
- Worker 定时轮询，用条件更新原子领取任务：
  `UPDATE knowledge_task SET status='PROCESSING' ... WHERE id=? AND status='PENDING'`，多实例并发只有一个能领取成功。
- 失败按指数退避重试（10s/20s/40s/80s/160s，上限 300s），达到 `max_attempts` 标记 `FAILED` 等待人工处理。
- `locked_until` 超时的任务自动回到 `PENDING`，防止进程崩溃后任务永久卡死。
- 所有任务体幂等：索引前先按文档清旧向量和旧 chunk 再重建；删除先删 Redis 向量再删 MySQL chunk，最后删文件。
- 删除是软删除，检索时兜底校验 `document.status == READY`，即使向量还没删干净也检索不到已删除文档。
- 新增 `DELETE /api/knowledge/documents/{id}` 和 `POST /api/knowledge/documents/{id}/reindex`。

**验证**：

- 上传 → 任务 `INGEST` 从 `PENDING` 到 `DONE`，文档变 `READY`。
- 重建 → 旧 chunk/向量被替换，chunk 数量不增加。
- 删除 → 任务 `DELETE` 完成，chunk、Redis 向量、磁盘文件全部清理，列表和检索都不再返回该文档。
- 删除后重新上传同一文件 → 文档重新激活并完成索引。

**状态**：已实现并验证。

---

## 问题 22：Ollama 故障时自动切换慢，健康检查是否计费、Key 过期能否发现

**现象**：

- Ollama 不可用时，第一次对话约 10.5 秒才切到 DeepSeek；冷却结束后又会重复一次。
- 不确定后台健康检查调用的是什么接口、会不会产生模型调用费用。
- 不确定“接口能通、但 API Key 过期”时，系统能不能发现。

**根因**：

- 没有后台探测，用户请求自己承担故障探测成本：主 provider 试 2 次，每次连接超时 5 秒，中间还有 0.5 秒退避。
- 冷却期 60 秒到期后，下一次用户请求又会完整撞一次，形成周期性慢请求。
- 健康状态只在真实请求失败时更新，页面无法提前显示 provider 不可用。
- Ollama 是“主机不可达、数据包被丢弃”，不是端口主动拒绝，所以每次都要等满连接超时，临时调用也不会很快返回。

**解决**：

- 新增 `LlmHealthChecker`，每 20 秒对每个 provider 调用 `GET {baseUrl}/models`，并携带 `Authorization`。
  - 这是模型列表元数据接口，**不调用 `/chat/completions`，不加载模型、不生成内容、不消耗 token**。
  - `2xx` → `recordSuccess`；非 2xx 或超时 → `recordFailure`，`available=false`，进入冷却。
- 请求路径直接跳过不可用 provider；有备用 provider 时每个只尝试 1 次；连接超时从 5 秒降到 2 秒。
- Key 过期检测：`/models` 会校验 Key，实测无 Key 和无效 Key 都返回 `401`。健康检查会把该 provider 标记不可用并自动切换；真实对话请求收到 401 也会触发同样的故障转移。
- 记录 `effectiveProvider / effectiveModel`，页面显示实际生效的模型；不可用 provider 显示红点和“不可用”；每 10 秒及每次对话后刷新。
- 健康检查只能发现**网络、服务、Key 级别**的故障。模型名写错、余额不足、模型不支持 tools、限流等问题仍要在真实请求时发现，由请求级故障转移兜底。

**验证**：

- 临时加入不可达 provider：请求按 `broken → ollama → deepseek` 自动切换并成功回答。
- Ollama 实际不可达时，后台探测提前标记，首次对话耗时 1.23 秒。
- `curl` 不带 Key、带无效 Key 调用 `/models` 均返回 401。
- `mvn test` 全部通过，`DeepSeekClientTest` 的 6 个用例包含故障转移与冷却。

**状态**：已实现并验证。完整演进过程见 `LLM_ROUTING.md`。

---

## 问题 23：流式对话的安全与资源控制缺口

**现象**：

- 对话、知识库、模型切换接口均无鉴权，任何能访问 8089 端口的人都能调用。
- 没有限流和最大并发限制，可以被反复发起请求，消耗 token、显存和连接数。
- Ollama 以明文 HTTP 暴露在局域网 `192.168.176.179:11434`，同网段可抓包；主动中间人攻击可以注入 RST 中断连接。
- 客户端中途断开后，后端不会取消上游模型请求，仍会把回答生成完，产生无效 token 消耗。
- 没有记录每次对话使用的 provider、model、token 用量、耗时、是否中断。

**根因**：

- MVP 阶段没有接入用户体系，`CLAUDE.md` 第 7 节要求的“接口鉴权”和“设备操作日志落库”尚未实现。
- 流式实现优先保证“回答完整落库”，没有把客户端断开信号传递到上游 OkHttp 请求。
- Ollama 默认网络配置未做隔离，也没有 TLS 反向代理。

**影响**：

- 未授权访问和资源滥用，可能造成费用、显存、并发耗尽。
- 局域网内对话内容可被窃听；主动攻击可中断流式输出。
- 出问题后无法定位是哪个模型、哪次请求、消耗多少 token。

**建议处理顺序**：

1. 接口鉴权：除登录接口外，全部校验用户 Token。
2. 按用户/IP 限流，限制最大并发和最大输出 token。
3. 客户端断开时取消上游 OkHttp Call，同时保存已生成的部分回答。
4. Ollama 限制在内网或 VPN 使用，必要时加 TLS 反向代理，不要暴露公网。
5. 记录 provider / model / token / 耗时 / 中断状态的审计日志。
6. 对 `POST /api/llm/config` 增加管理员权限控制。

**状态**：待处理（仅记录，未改动代码）。
