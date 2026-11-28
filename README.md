# 大模型智能家居控制平台（DeepSeek 驱动）

> 用自然语言控制全屋设备，并逐步扩展为可切换身份的家庭智能管家。
> 本仓库是商业化重写版本；设备协议联调已在原型项目 `D:\git\SpringAITest` 验证，本仓库直接按生产标准建设。

---

## 一、项目定位

| 维度 | 说明 |
|------|------|
| 核心价值 | 大模型语义理解 + 多设备编排，让用户用自然语言控制全屋设备 |
| 设备生态 | Home Assistant 做协议转换，复用其 2000+ 设备集成 |
| 商用底座 | 复用机智云 PaaS 的用户体系、设备管理、远程通道、OTA |
| 大模型 | 云端 DeepSeek 为主，本地小模型（Ollama）做降本分流（规划中） |
| 知识能力 | 设备说明书、场景、设备别名、用户记忆的语义检索（规划中） |
| 技术栈 | Java 17 / Spring Boot 3.5 / MyBatis-Plus / MySQL 8 / Redis / MQTT / OkHttp |

### 两条链路

1. **控制链路（确定性）**：自然语言 → 意图/工具调用 → Java 参数校验 → HA / 机智云 → 真实设备
2. **知识链路（概率性）**：文档/场景/设备/记忆 → 向量检索 → 候选结果 → 结构化校验或生成回答

控制链路要求低延迟、可审计、可回滚；知识链路允许一定概率误差，但必须给出依据。

---

## 二、当前进度

| 能力 | 状态 | 说明 |
|------|------|------|
| 工程骨架 | 已完成 | Java 17 + Boot 3.5.7、统一 Result、全局异常、traceId、配置外置 |
| DeepSeek 对话 | 已完成 | 手写 OkHttp 客户端，支持系统提示词、超时、重试、工具定义 |
| 工具层 | 已完成 | `BaseTool`、`ToolResult`、`ToolRegistry`、`ControlLightTool` |
| Home Assistant 控制 | 已完成 | `HomeAssistantClient` + 设备名映射 + 能力校验；HA 2026.10.4 已接入，宿舍1 可控制，客厅灯当前离线 |
| 设备别名映射 | 已完成 | `device.aliases` 已接入，客厅灯/宿舍灯等别名均可映射到实体 |
| 数据库设计 | 已落地 | 6 张表 + 7 条示例场景已创建（`db/schema.sql`、`db/seed_dev.sql`） |
| 会话落库 | 已完成 | `chat_session` / `chat_message` 已接通，本地用户 `user_id=1` |
| Web 对话页 | 已完成 | 已复刻 SpringAITest 页面，接入 `/api/chat/stream`；当前一次性返回，真流式待 Spring AI |
| 工具调用闭环 | 已完成 | 会话记忆 → 大模型 → tool_calls → ToolRegistry → 结果回传 |
| 防幻觉与状态校验 | 已完成 | 注入真实设备清单；未调用工具禁止声称成功；下发前检查实体是否 unavailable |
| 设备同步 | 已完成 | `DeviceSyncService` + 5 分钟轮询 + `POST /api/devices/sync` + 页面按钮 + 运行时合并 |
| 单元测试 | 已完成 | 52 个测试通过，含 MockWebServer 协议测试 |
| Spring AI 迁移 | 进行中 | 计划 1.0.1，DeepSeek / 智谱 / Ollama starter |
| 场景/设备语义检索 | 未开始 | 智谱 `embedding-2` + Redis Stack |
| 长期记忆 | 未开始 | `user_memory` 表 + 向量检索 |
| Ollama 本地小模型 | 未开始 | 建议 `qwen2.5:7b-instruct` |

---

## 三、整体架构

### 3.1 运行架构

```
浏览器 / APP（对话页）
        │ HTTP / 流式 text/plain
        ▼
┌─────────────────────────────────────────────┐
│ controller 层                                │
│ ChatController / DeviceController / ...      │
└──────────────────┬──────────────────────────┘
                   ▼
┌─────────────────────────────────────────────┐
│ service 层                                   │
│ ChatService / DeviceService / SceneService   │
│  ├─ 会话与短期记忆（chat_session/message）    │
│  ├─ 身份 persona 与工具白名单                 │
│  └─ 模型级联路由                              │
└──────────────────┬──────────────────────────┘
                   ▼
┌─────────────────────────────────────────────┐
│ 模型级联                                     │
│ L0 规则 + 结构化校验（0 token）               │
│ L1 本地小模型 Ollama（规划）                  │
│ L2 云端大模型 DeepSeek                       │
└──────────────────┬──────────────────────────┘
                   ▼
┌─────────────────────────────────────────────┐
│ tool 层（每个工具一个类，参数在 Java 层校验）  │
│ control_light / control_switch / run_scene   │
│ query_status / search_knowledge / ...        │
└──────────────────┬──────────────────────────┘
                   ▼
┌─────────────────────────────────────────────┐
│ client 层（所有外部调用集中在这里）            │
│ DeepSeekClient / HomeAssistantClient         │
│ GizwitsClient / MqttClient                   │
└──────────────────┬──────────────────────────┘
                   ▼
        HA REST / 机智云 Open API / MQTT
                   ▼
              真实设备
```

### 3.2 知识链路

```
文档 / 场景 / 设备 / 用户记忆
        │ 解析、按标题切分、补充别名与属性
        ▼
智谱 embedding-2（1024 维）
        ▼
VectorStore（Redis Stack，规划中）
        ▲
        │ top-k + 阈值 + 结构化校验
用户问题 ──► search_knowledge / 语义实体链接
        ▼
候选 scene_id / entity_id / 历史片段
        ▼
工具执行或模型生成回答（带来源）
```

### 3.3 模型级联

| 层级 | 做什么 | 升级条件 | 成本 |
|------|--------|----------|------|
| L0 规则层 | 设备别名、指令模板、场景精确匹配、语义候选 + 结构化校验 | 未命中或低置信 | 0 token |
| L1 本地小模型 | 意图识别、工具调用（Ollama） | 校验失败、超时、低置信 | 本地算力 |
| L2 云端大模型 | 复杂指令、多轮、知识推理 | — | DeepSeek token |

原则：

- 向量相似度高 **不等于** 指令合法，必须再过结构化校验
- 状态相关指令（“再亮一点”）不做语义缓存复用
- 高危场景（离家、睡眠、全屋关灯）必须二次确认
- 每级都要有指标：命中率、升级率、平均 token、延迟、失败率

---

## 四、代码结构

```
com.smarthome.ai
├── SmartHomeApplication.java
├── common/
│   ├── result/            Result<T>、ResultCode
│   ├── exception/         BusinessException、GlobalExceptionHandler
│   ├── filter/            TraceIdFilter
│   └── constant/          DeviceConstants
├── config/
│   ├── DeepSeekProperties / DeepSeekConfig
│   └── HomeAssistantProperties / HomeAssistantConfig
├── controller/
│   ├── SystemController   GET /api/system/ping
│   ├── ChatController     GET /api/chat/stream
│   └── DeviceController   POST /api/devices/sync
├── client/
│   ├── LlmClient          大模型抽象
│   ├── DeepSeekClient     DeepSeek 实现
│   └── HomeAssistantClient
├── service/
│   ├── ChatService / DeviceService / DeviceSyncService
│   ├── DeviceSyncScheduler 定时同步（5 分钟）
│   └── impl/ChatServiceImpl / DeviceServiceImpl / DeviceSyncServiceImpl
├── entity/
│   └── ChatSession / ChatMessage / Device
├── mapper/
│   └── ChatSessionMapper / ChatMessageMapper / DeviceMapper
├── tool/
│   ├── BaseTool / ToolResult / ToolRegistry
│   └── ControlLightTool
├── dto/
│   ├── llm/               大模型消息与工具定义
│   ├── ha/                Home Assistant 状态
│   └── resp/              同步结果等响应 DTO
├── prompt/
│   └── SystemPromptLoader
└── （规划）knowledge / memory / persona / router

src/main/resources
├── static/                对话页面 index.html / app.js / style.css
├── db/                    建表与示例数据
└── application.yml        公共配置
```

### 分层规则

- `controller` 只能调 `service`，不能跨层调 `mapper` / `client`
- `service` 可调 `tool` / `client`，不能反向依赖 controller
- `client` 只封装外部调用，不写业务判断
- `tool` 负责 Function Calling 的参数校验与编排
- `common` 不依赖任何业务包

---

## 五、数据库设计

建表脚本：`src/main/resources/db/schema.sql`
开发种子场景：`src/main/resources/db/seed_dev.sql`

### 5.1 ER 关系

```
app_user 1 ───< chat_session 1 ───< chat_message
    │
    ├──< device
    ├──< scene
    └──< user_memory
```

### 5.2 表说明

| 表 | 用途 | 关键字段 |
|----|------|----------|
| `app_user` | 用户（第一版只有本地单用户） | `id`、`username`、`display_name`、`status` |
| `chat_session` | 一次对话 | `session_id`（UUID）、`user_id`、`persona`、`title`、`last_active_at` |
| `chat_message` | 对话消息、短期记忆、审计 | `session_id`、`role`、`content`、`tool_calls`、`tool_call_id`、`model`、token 用量 |
| `device` | HA 实体的本地映射 | `entity_id`、`friendly_name`、`domain`、`room`、`aliases`、`capabilities`、`available`、`last_seen_at` |
| `scene` | 场景（支持几千条历史数据） | `name`、`description`、`aliases`、`actions`(JSON)、`risk_level`、`vector_status` |
| `user_memory` | 长期记忆 | `memory_type`、`content`、`importance`、`vector_status` |

### 5.3 关键设计

1. **`chat_session.id` 与 `session_id` 分离**
   - `id` 是自增主键，不对外暴露
   - `session_id` 是 UUID，前端每次“新建对话”生成一个
   - 服务端必须校验 session 属于当前用户

2. **`scene.actions` 使用 JSON 数组**
   ```json
   [
     {"device_name": "客厅主灯", "power": "off"},
     {"device_name": "客厅窗帘", "position": 0},
     {"device_name": "卧室灯", "power": "on", "brightness": 20}
   ]
   ```
   几千条场景用 JSON 足够；后续需要“哪些场景用了某设备”时再拆动作表。

3. **`scene.risk_level`**
   - `0`：普通场景，可直接执行
   - `1`：高危场景（离家/睡眠/全屋关灯），必须二次确认

4. **`vector_status` + `embedding_version`**
   - `vector_status`：0 待索引 / 1 已索引 / 2 失败
   - `embedding_version`：更换 embedding 模型后，据此重建向量

5. **设备状态不落库**
   - `device` 表只存映射、别名、能力
   - `available` 表示“HA 中是否存在该实体”，不是在线状态
   - 开关/亮度等实时状态以 HA / MQTT 为准

### 5.4 sessionId 是什么

- `userId` 回答“是谁”，`sessionId` 回答“是哪一次对话”
- 一次“新建对话”对应一个 sessionId
- 用途：加载最近 N 轮上下文、消息落库、隔离不同对话、长期记忆按用户隔离
- 第一版本地单用户：`user_id = 1`，sessionId 由前端生成、服务端校验/创建

---

## 六、外部接口

### 6.1 已实现

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/` | 对话页面（`static/index.html`） |
| GET | `/api/chat/stream?message=&sessionId=` | 对话接口，返回 `text/plain`；响应头 `X-Session-Id` 返回会话 ID；当前一次性返回全文 |
| GET | `/api/system/ping` | 骨架自检，返回统一 `Result` |
| GET | `/api/devices` | 设备列表，返回本地元数据 + HA 实时在线状态 |
| POST | `/api/devices/sync` | 手动同步 HA 设备，返回新增/更新/离线数量 |

非流式接口统一返回格式：

```json
{ "code": 200, "message": "success", "data": {} }
```

`/api/chat/stream` 是流式接口，按前端聊天页的约定直接返回文本，不使用 `Result` 包裹。

### 6.2 规划中

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/api/chat/sessions` | 创建会话 |
| GET | `/api/devices` | 设备列表 |
| POST | `/api/scenes/import` | 场景批量导入 |

### 6.3 Home Assistant 指令示例

```http
POST http://<HA_HOST>:8123/api/services/light/turn_on
Authorization: Bearer <HA_TOKEN>
Content-Type: application/json

{"entity_id":"light.living_room","brightness_pct":70,"color_temp_kelvin":3000}
```

- `brightness_pct`：0-100
- `color_temp_kelvin`：2700-6500
- 查询状态：`GET /api/states/{entity_id}`

---

## 七、配置与启动

### 7.1 环境要求

- JDK 17（命令行 `java` 可能是 1.8，Maven 会使用 `JAVA_HOME` 的 17）
- Maven 3.9+
- MySQL 8.0（本地 3306）
- Redis Stack（已通过 Docker 启动，向量检索待接入）
- Home Assistant（已通过 Docker 运行，设备统一经 HA 接入）

### 7.2 本地配置

`application.yml` 只保留默认值和环境变量占位，真实密钥放在 **`application-local.yml`**（已在 `.gitignore` 中忽略）：

```yaml
deepseek:
  api-key: sk-***

spring:
  ai:
    zhipuai:
      api-key: ***
      embedding:
        options:
          model: embedding-2
```

数据库密码也建议通过 `MYSQL_PASSWORD` 环境变量或本地配置注入，不要提交到仓库。

Home Assistant 配置（同样放 `application-local.yml`）：

```yaml
home-assistant:
  base-url: http://127.0.0.1:8123
  token: ***
```

常用环境变量：

| 变量 | 用途 |
|------|------|
| `DEEPSEEK_API_KEY` | DeepSeek Key |
| `MYSQL_URL` / `MYSQL_USERNAME` / `MYSQL_PASSWORD` | MySQL 连接 |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | Redis |
| `HA_BASE_URL` / `HA_TOKEN` | Home Assistant |
| `SPRING_PROFILES_ACTIVE` | 默认 `local` |

### 7.3 初始化数据库

```bash
mysql -u root -p < src/main/resources/db/schema.sql
mysql -u root -p < src/main/resources/db/seed_dev.sql   # 可选，示例场景
```

### 7.4 启动

```bash
mvn spring-boot:run
# 或
mvn clean package
java -jar target/smart-homer-1.0.0-SNAPSHOT.jar
```

启动后打开 `http://localhost:8080/` 即可使用对话页面。

### 7.5 Redis Stack（已就绪）

本机已通过 Docker 启动 `smarthome-redis-stack`，端口 6379，RediSearch 可用。

Docker Hub 直连不通时，可先从国内镜像源拉取：

```bash
docker pull docker.m.daocloud.io/redis/redis-stack-server:latest
docker tag docker.m.daocloud.io/redis/redis-stack-server:latest redis/redis-stack-server:latest
docker run -d --name smarthome-redis-stack -p 6379:6379 redis/redis-stack-server:latest

# 验证
docker exec smarthome-redis-stack redis-cli PING
docker exec smarthome-redis-stack redis-cli MODULE LIST
```

普通 Redis 不支持向量检索；向量库切换通过 Spring AI 的 `VectorStore` 接口完成，业务代码不需要改。

### 7.6 Home Assistant（已接入）

本机通过 Docker 运行 HA 2026.10.4：

```bash
docker run -d --name homeassistant --restart=unless-stopped \
  -e TZ=Asia/Shanghai \
  -v D:/homeassistant:/config \
  -p 8123:8123 \
  docker.m.daocloud.io/homeassistant/home-assistant:stable
```

- 管理页面：`http://localhost:8123`
- 已在 HA 中添加 Yeelight 集成，实体名：`客厅灯`
- 长期访问令牌写入 `application-local.yml` 的 `home-assistant.token`
- 设备统一经 HA 接入；不要在 Java 侧再写品牌协议适配器
- HA 会长期占用灯泡的局域网连接，手机 Yeelight App 调试时可能抢占，建议错开使用

---

## 八、测试

```bash
mvn test
```

当前 54 个测试：

| 测试 | 覆盖 |
|------|------|
| `DeepSeekClientTest` | 系统提示词注入、工具定义序列化、5xx 重试、401 不重试、Key 缺失 |
| `HomeAssistantClientTest` | 状态解析、服务调用、HTTP 错误、Token 缺失 |
| `DeviceServiceImplTest` | 精确/模糊匹配、设备别名、设备上下文、设备列表在线状态、未同步设备、多设备歧义、设备不存在、domain 过滤 |
| `DeviceSyncServiceImplTest` | 新增/更新/离线标记、保留用户字段、domain 过滤、HA 失败不修改、并发锁跳过 |
| `ControlLightToolTest` | 开关、亮度、色温、越界、能力不支持、离线设备、参数类型错误 |
| `ToolRegistryTest` | 工具注册、定义生成、参数解析、未知工具、重名 |
| `ChatServiceImplTest` | 会话落库、工具调用循环、未调工具成功声明拦截、最大轮次、空消息、会话归属 |
| `GlobalExceptionHandlerTest` | 统一返回、业务异常、参数校验、请求体格式 |
| `SmartHomeApplicationTests` | Spring 上下文加载 |

外部协议测试使用 MockWebServer，不依赖真实设备和大模型。

---

## 九、开发约束

以 `CLAUDE.md` 为准，重点：

- 分层：`controller → service → client`，禁止跨层
- 所有外部调用封装在 `client` 层
- 工具参数必须 Java 层校验，模型不能直接生成设备指令
- 统一返回 `Result<T>`，异常不泄漏堆栈
- 日志带 traceId，禁止 `System.out.println`
- 禁止硬编码密钥、设备 ID、API 地址
- 高危操作二次确认，设备操作日志落库

引入 Spring AI、Ollama、Redis Stack 等新框架/中间件时，需要同步更新 `CLAUDE.md` 并说明理由。

---

## 十、路线图

### 切片 1：对话 + 控制（基本完成）
- 已完成：复刻聊天页，实现 `/api/chat/stream`
- 已完成：sessionId 会话落库（本地用户）
- 已完成：工具调用循环 + `ControlLightTool`
- 已完成：HA 接入 + 设备别名映射（统一设备通道）
- 已完成：设备同步（5 分钟轮询 + 手动接口 + 页面按钮 + 并发锁）
- 待做：Spring AI 1.0.1 迁移与真正的 token 流式输出
- 待做：L0 设备别名/指令规则

### 切片 2：语义检索
- 智谱 embedding-2
- Redis Stack（或先用 SimpleVectorStore）
- `device` / `scene` 索引，语义候选 + 结构化校验
- `search_knowledge` 工具与文档导入

### 切片 3：降本与记忆
- Ollama + 模型路由（L0/L1/L2）
- `user_memory` 长期记忆检索
- 各层命中率、升级率、token 成本指标

---

## 十一、文档索引

| 文档 | 用途 |
|------|------|
| `README.md` | 项目架构、数据库、启动说明（本文件） |
| `CLAUDE.md` | AI 编程助手开发约束 |
| `SYSTEM_PROMPT.md` | 大模型运行时行为准则 |
| `src/main/resources/db/schema.sql` | 数据库建表脚本 |
| `src/main/resources/db/seed_dev.sql` | 开发示例场景 |

## 十二、参考

- 机智云文档：https://docs.gizwits.com/
- Home Assistant REST API：https://developers.home-assistant.io/docs/api/rest/
- DeepSeek API：https://platform.deepseek.com/docs
- Spring AI：https://docs.spring.io/spring-ai/reference/
