# CLAUDE.md — 项目开发约束文档

> 本文件是 AI 编程助手在本项目中生成/修改代码时的**最高优先级约束**。
> 每次写代码前必须先完整阅读本文档，严格按照以下规范执行。
> 与本文档冲突的"最佳实践"一律以本文档为准。

---

## 一、项目概述

**项目名称：** 大模型智能家居控制平台（DeepSeek 驱动）

**核心目标：** 用 DeepSeek 大模型做语义理解，通过 Home Assistant 边缘网关控制多品牌智能家居设备，底层商用能力复用机智云 PaaS。

**技术栈（硬约束，不允许更换）：**
- 语言：Java 17
- 框架：Spring Boot 3.x
- 大模型：DeepSeek API（兼容 OpenAI 格式）
- IoT 云端：机智云 Open API
- 消息队列：MQTT（Eclipse Paho 客户端）
- 数据库：MySQL 8.0
- 缓存：Redis
- 构建工具：Maven

**禁止使用：**
- ❌ Python 写后端业务逻辑（只用 Java）
- ❌ 引入未在上面列出的新框架/中间件，除非明确说明理由
- ❌ 用 JSP / Thymeleaf 等服务端模板，纯 REST API 风格

---

## 二、项目架构分层（必须严格遵守）

### 2.1 五层架构

```
┌─────────────────────────────────┐
│  controller 层     对外 REST 接口 │
├─────────────────────────────────┤
│  service 层        业务逻辑编排   │
├─────────────────────────────────┤
│  tool 层           大模型工具函数 │
├─────────────────────────────────┤
│  client 层         外部 API 封装  │
├─────────────────────────────────┤
│  mapper / entity   数据持久层     │
└─────────────────────────────────┘
```

### 2.2 分层调用规则

- `controller` 只能调 `service`，不能跨层调 `mapper`
- `service` 之间可以互相调用，但不能反向依赖 controller
- `tool` 层是大模型 Function Calling 的实现入口，每个工具函数一个类
- `client` 层封装所有外部调用：DeepSeek API、机智云 API、HA API、MQTT
- 绝对禁止跨层直连：controller → mapper、service → 外部 HTTP 直接写在业务里

---

## 三、包结构规范

```
com.smarthome.ai
├── SmartHomeApplication.java
├── common/                    # 通用工具
│   ├── result/                 # 统一返回结果 Result<T>
│   ├── exception/              # 全局异常定义
│   ├── constant/               # 常量
│   └── util/                   # 工具类
├── config/                     # 配置类
│   ├── DeepSeekConfig.java
│   ├── MqttConfig.java
│   ├── RedisConfig.java
│   └── WebConfig.java
├── controller/                 # 对外接口
│   ├── ChatController.java     # 大模型对话接口
│   ├── DeviceController.java   # 设备管理接口
│   └── UserController.java     # 用户接口
├── service/                   # 业务逻辑
│   ├── ChatService.java
│   ├── DeviceService.java
│   ├── SceneService.java
│   └── impl/
├── tool/                      # 大模型工具函数（核心）
│   ├── BaseTool.java           # 工具基类
│   ├── ControlLightTool.java   # 控制灯光
│   ├── ControlSwitchTool.java  # 控制开关
│   ├── ControlCurtainTool.java  # 控制窗帘
│   ├── ControlAcTool.java       # 控制空调
│   ├── QueryStatusTool.java     # 查询状态
│   ├── QueryEnvTool.java        # 查询环境
│   └── RunSceneTool.java        # 执行场景
├── client/                    # 外部 API 客户端封装
│   ├── DeepSeekClient.java      # DeepSeek 调用封装
│   ├── GizwitsClient.java       # 机智云 API 封装
│   ├── HomeAssistantClient.java # HA REST API 封装
│   └── MqttClient.java          # MQTT 收发封装
├── entity/                    # 数据库实体
├── dto/                       # 数据传输对象
│   ├── req/                    # 请求 DTO
│   └── resp/                   # 响应 DTO
├── mapper/                    # MyBatis-Plus Mapper
└── prompt/                    # Prompt 模板管理
    └── SystemPromptLoader.java  # 加载 SYSTEM_PROMPT.md
```

---

## 四、大模型工具函数开发规范

### 4.1 每个工具类必须遵循的格式

所有工具类实现同一个接口 `BaseTool`：

```java
public interface BaseTool {
    // 工具函数名（对应 DeepSeek Function Calling 的 name）
    String getToolName();
    
    // 工具描述（给大模型看的 function description）
    String getToolDescription();
    
    // JSON Schema 格式的参数定义
    String getParametersSchema();
    
    // 执行工具，返回结构化结果
    ToolResult execute(Map<String, Object> args);
}
```

### 4.2 工具函数开发硬性要求

1. **参数校验必须在 Java 层做**，不能信任大模型传过来的参数
   - 亮度必须校验 0-100
   - 色温必须校验 2700-6500
   - 温度必须校验 16-30
   - 设备名必须做模糊匹配映射到真实设备 ID

2. **工具执行结果必须结构化返回**，包含：
   - `success`：是否成功
   - `message`：给用户看的自然语言结果
   - `data`：设备状态数据（可选）

3. **绝对不能让大模型直接生成设备控制指令**，所有真实操作必须经过 Java 层校验后调用机智云 API。

---

## 五、外部 API 调用规范

### 5.1 DeepSeek Client 封装要求

- 所有 DeepSeek 调用必须经过 `DeepSeekClient` 类，禁止散落在业务代码里
- 必须加载 `SYSTEM_PROMPT.md` 作为 system message
- 必须传入所有工具函数的 JSON Schema 定义
- 必须处理 API 超时、重试、异常降级
- API Key 从 `application.yml` 读取，硬编码到代码里

### 5.2 机智云 Client 封装要求

- 所有机智云 API 调用必须经过 `GizwitsClient` 类
- Token 管理：自动获取、缓存、过期刷新
- 所有 HTTP 调用加超时（连接 5s，读取 10s）
- 统一错误处理：HTTP 非 2xx 抛自定义异常

### 5.3 MQTT 使用规范

- 主题格式统一：`ha/status/{type}/{device}` 和 `cloud/command/{type}/{device}`
- 消息体统一用 JSON，字段名用小驼峰
- 状态上报：MQTT 消息 → 更新 Redis 缓存 → 发 Spring Event
- 指令下发：service 层调用 MqttClient.publish() 发命令到 HA

---

## 六、代码风格规范

### 6.1 命名

- 类名：大驼峰，`XxxController` / `XxxService` / `XxxTool` / `XxxClient`
- 方法名：小驼峰，动词开头 `controlLight()` / `queryStatus()` / `publishCommand()`
- 变量：小驼峰，`deviceName` / `brightness` / `colorTemp`
- 常量：全大写下划线 `MAX_BRIGHTNESS` / `DEFAULT_COLOR_TEMP`
- 包名：全小写

### 6.2 必须遵守

- 所有接口返回统一格式 `Result<T>`：
  ```java
  { "code": 200, "message": "success", "data": {...} }
  ```
- 所有外部参数必须做校验（`@Validated` + 自定义校验注解）
- 所有外部 API 调用必须加 try-catch，不能让异常直接抛给前端
- 日志：关键操作打 info 日志，异常打 error 日志，带 traceId
- 禁止 `System.out.println()`，用 Slf4j Logger

### 6.3 禁止

- ❌ 硬编码设备 ID、API 地址、密钥
- ❌ 在 Controller 里写业务逻辑
- ❌ 把 HTTP 调用散落在 Service 里（必须封装到 Client 层）
- ❌ 吞异常（catch 了不打日志不处理）
- ❌ 魔法数字（亮度 100、色温 3000 这种要定义常量）

---

## 七、安全约束（红线）

1. **设备控制必须做权限校验**：当前用户只能控制自己绑定的设备
2. **高危操作必须二次确认**：批量关设备、全屋场景切换
3. **大模型输出必须经过参数校验层**，不能直接执行
4. **所有设备操作日志必须落库**：谁、什么时候、控制了什么设备、结果如何
5. **API 接口必须鉴权**：除登录接口外，所有接口必须校验用户 Token

---

## 八、开发优先级（MVP 阶段先做这些）

按以下顺序开发，不要跳步：

1. ✅ 项目骨架 + 统一返回格式 + 全局异常处理
2. ✅ `DeepSeekClient` 封装 + System Prompt 加载
3. ✅ 第一个工具：`ControlLightTool` + 调用 HA REST API 控制灯
4. ✅ `/api/chat` 对话接口：接收用户消息 → 调 DeepSeek → 执行工具 → 返回结果
5. ✅ 接入 MQTT，做设备状态上报
6. ✅ 对接机智云 Open API
7. ⏳ 其余工具函数（开关、窗帘、空调、场景）
8. ⏳ 用户体系、设备管理接口

---

## 九、生成代码时的自检清单

每次生成代码后，自己检查一遍：

- [ ] 分层是否正确？controller → service → client，没有跨层
- [ ] 外部 API 调用是否都封装在 client 层？
- [ ] 工具函数是否做了参数合法性校验？
- [ ] 有没有硬编码的地址、密钥、设备 ID？
- [ ] 异常是否都捕获并打日志了？
- [ ] 返回值是否统一用 Result<T>？
- [ ] 命名是否符合规范？
- [ ] 是否符合 Java 17 + Spring Boot 3 语法？

---

## 十、参考文档位置

- 整体架构说明：`README.md`
- 大模型 System Prompt：`SYSTEM_PROMPT.md`
- 机智云 API 文档：https://docs.gizwits.com/
- DeepSeek API 文档：https://platform.deepseek.com/docs
- Home Assistant REST API：https://developers.home-assistant.io/docs/api/rest/
