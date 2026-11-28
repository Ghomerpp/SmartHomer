# 大模型路由与故障转移演进记录

> 本文记录从“固定 DeepSeek 配置”到“多 provider 运行时切换 + 自动故障转移 + 后台健康检查”的完整演进过程。
> 涉及配置：`application.yml`、`application-local.yml`（本地私有，禁止提交）。
> 涉及接口：`/api/llm/config`、`/api/llm/models`。

---

## 一、起点：只能改配置重启

最初的配置只有一套：

```yaml
deepseek:
  base-url: https://api.deepseek.com
  api-key: ${DEEPSEEK_API_KEY:}
  model: deepseek-chat
```

`DeepSeekClient` 启动时通过 `DeepSeekProperties` 读取一次，之后不会重新加载。

切换模型只有三种方式，而且都必须重启：

1. 修改 `application-local.yml`，重新打包/重启；
2. 启动参数：`--deepseek.model=...`；
3. 环境变量：`DEEPSEEK_MODEL=...`。

**问题**：每次切换都要重启，无法在 Ollama 和 DeepSeek 之间随时切换。

---

## 二、第一次演进：运行时手动切换

### 目标

用户希望不重启就切换本地 Ollama 和云端 DeepSeek。

### 设计

把“一套连接参数”扩展成多 provider：

```yaml
llm:
  active: ollama
  providers:
    ollama:
      base-url: http://192.168.176.179:11434/v1
      api-key: ollama
      model: qwen3:8b
    deepseek:
      base-url: https://api.deepseek.com
      api-key: ${DEEPSEEK_API_KEY:}
      model: deepseek-chat
```

新增：

- `LlmProperties`：绑定 `llm.providers`。
- `LlmSettings`：一次请求使用的完整参数快照（provider / baseUrl / apiKey / model）。
- `LlmConfigService`：保存所有 provider 和当前 `active`。
- `DeepSeekClient`：每次请求调用 `llmConfigService.current()`，动态拼 URL、Key、模型名。

### 接口与页面

```http
GET  /api/llm/config
POST /api/llm/config  { "provider": "deepseek", "model": "deepseek-chat" }
GET  /api/llm/models?provider=ollama
```

页面上提供一个模型选择器，选中后调用 `POST /api/llm/config`，下一次对话立即生效，不需要重启。

### 结果

- 手动切换成功，DeepSeek / Ollama 来回切换都不用重启。
- 但这一版**没有自动故障转移**：
  - Ollama 挂了，请求重试后直接报错；
  - 需要用户手动去页面选 DeepSeek；
  - 页面顶部显示的是“用户选的 provider”，不是“实际成功的 provider”。

---

## 三、第二次演进：自动故障转移

### 目标

Ollama 不可用时，自动把请求路由到 DeepSeek 或其他可用 provider。

### 设计

新增 `LlmHealthTracker`：

- 记录每个 provider 的连续失败次数；
- 达到 `failure-threshold` 后进入冷却期 `cooldown-seconds`；
- 冷却期内请求跳过该 provider；
- 冷却结束允许再探测一次，成功则恢复。

`DeepSeekClient.chat()` 的候选顺序：

```
1. 当前 active provider
2. 其他 provider（按配置顺序）
3. 冷却中的 provider 作为最后兜底
```

失败处理：

- 某个 provider 调用失败 → `recordFailure` → 尝试下一个；
- 某个 provider 成功 → `recordSuccess` → `recordEffective`；
- 全部失败 → 返回最后一次错误。

新增 `effectiveProvider / effectiveModel`：

- `activeProvider`：用户选择的偏好；
- `effectiveProvider`：最近一次真正成功的 provider。

页面改为自定义下拉菜单：

- 顶部显示实际生效的模型；
- 不可用的 provider 显示红点和“不可用”；
- 不可用的模型名显示红色；
- 每次对话后和每 10 秒刷新一次状态。

### 结果

真实演练（临时加入一个不可达 provider）：

```
provider=broken  → 连接失败
provider=ollama  → 也连接失败（当时 Ollama 实际不可达）
provider=deepseek → 成功回答
```

但这次暴露出新问题：**切换太慢**。

---

## 四、第三次演进：降低切换延迟

### 现象

Ollama 不可达时，第一次对话约 **10.5 秒**才切到 DeepSeek。

### 根因

1. 主 provider 试 2 次，每次连接超时 5 秒；
2. 两次之间还有 `500ms` 退避；
3. 冷却期只有 60 秒，过期后下一次用户请求又要完整撞一次；
4. Ollama 主机是“不可达、丢包”，不是“端口主动拒绝”，所以每次都必须等满连接超时。

此时序：

```
试 Ollama 第 1 次 → 5 秒
退避 0.5 秒
试 Ollama 第 2 次 → 5 秒
→ 约 10.5 秒后才请求 DeepSeek
```

### 解决方案

1. 新增 `LlmHealthChecker` 后台任务：
   - 每 20 秒对每个 provider 调用 `GET {baseUrl}/models`；
   - 使用独立的短超时客户端（连接 3 秒、读取 8 秒）；
   - 成功 → `recordSuccess`，失败 → `recordFailure`。

2. 用户请求不再承担探测成本：
   - 请求路径直接跳过 `available=false` 的 provider；
   - 只有后台还没探测到时，才会在请求里尝试一次。

3. 降低单次失败等待：
   - 有备用 provider 时，每个 provider 只尝试 **1 次**；
   - 连接超时从 5 秒降到 **2 秒**；
   - 只有一个 provider 时才保留 3 次重试。

4. 恢复自动化：
   - 后台探测成功会立即清除冷却状态；
   - provider 恢复后最多一个探测周期（20 秒）就能重新使用。

### 结果

| 场景 | 优化前 | 优化后 |
|---|---|---|
| Ollama 不可用，首次对话 | 约 10.5 秒 | **1.23 秒** |
| 之后每次对话 | 约 1 秒 | 约 1 秒 |
| 冷却到期后的探测 | 用户请求承担 10.5 秒 | 后台完成，用户无感 |

---

## 五、当前完整流程

### 1. 手动切换

```
用户在页面选择 DeepSeek
  → POST /api/llm/config
  → active = effective = deepseek
  → 清除 deepseek 的冷却状态
  → 下一次对话直接使用 DeepSeek
  → 页面立即显示 "DeepSeek · deepseek-chat"
```

### 2. 自动故障转移

```
后台每 20 秒探测：
  GET {baseUrl}/models
    成功 → available = true
    失败 → available = false，进入冷却

用户发消息：
  候选 = active + 其他可用 provider（冷却中的排最后）
  跳过 available=false 的 provider
  逐个尝试（有备用时每个 1 次，连接超时 2 秒）
    失败 → 标记失败，换下一个
    成功 → recordEffective，返回结果
```

### 3. 自动恢复

```
后台探测到 Ollama 恢复
  → recordSuccess(ollama)
  → available = true
  → 下一次对话，因为 active 仍是 Ollama，自动用回 Ollama
```

---

## 六、健康检查详解

### 调用的是什么

```http
GET https://api.deepseek.com/models
Authorization: Bearer <API Key>

GET http://192.168.176.179:11434/v1/models
Authorization: Bearer ollama
```

只查模型列表这个元数据接口，**不调用 `/chat/completions`，不加载模型，不生成内容，不消耗 token**。

### 会不会产生费用

- 不产生 token 费用；
- 每个 provider 每 20 秒一次，两个 provider 约 6 次/分钟、8640 次/天；
- Ollama 是本地/局域网服务，无费用；
- DeepSeek 的 `/models` 是元数据接口，通常不计 token 费用，只占少量请求配额。

### Key 过期能不能发现

能。`/models` 会校验 Authorization：

| 请求 | DeepSeek 返回 |
|---|---|
| 不带 Key | `401 Authentication Fails` |
| 无效 Key | `401 Your api key is invalid` |
| 正常 Key | `200` + 模型列表 |

健康检查收到 401 → 标记该 provider 不可用 → 自动切换。真实对话请求收到 401 也会触发同样的故障转移。

### `/models` 查不出来的问题

| 故障 | 能否提前发现 | 实际处理 |
|---|---|---|
| 网络不通、主机不可达 | ✅ | 后台标记 |
| Key 过期 / 无效 | ✅ | 后台标记 |
| 服务 5xx | ✅ | 后台标记 |
| 模型名写错 | ❌ | 真实请求失败后切换 |
| 余额不足 / 欠费 | ⚠️ 不一定 | 真实请求失败后切换 |
| 模型不支持 tools | ❌ | 真实请求失败后切换 |
| 模型过载 / 限流 | ⚠️ 不一定 | 真实请求失败后切换 |

因此策略是：

> **后台负责发现服务级、Key 级故障；模型级、余额级问题由真实请求发现，再由故障转移兜底。**

---

## 七、配置项

| 配置 | 默认值 | 说明 |
|---|---|---|
| `llm.active` | `deepseek` | 启动时默认 provider |
| `llm.failover-enabled` | `true` | 是否启用自动故障转移 |
| `llm.failure-threshold` | `1` | 连续失败几次进入冷却 |
| `llm.cooldown-seconds` | `60` | 冷却时长 |
| `llm.health-check-initial-delay-ms` | `5000` | 启动后首次探测延迟 |
| `llm.health-check-interval-ms` | `20000` | 后台探测间隔 |
| `deepseek.connect-timeout` | `5s`（本地配置 `2s`） | 聊天连接超时 |
| `deepseek.read-timeout` | `60s`（本地配置 `180s`） | 聊天读取超时 |

---

## 八、接口

| 接口 | 说明 |
|---|---|
| `GET /api/llm/config` | 当前 active、effective、provider 列表和可用状态 |
| `POST /api/llm/config` | `{provider, model}` 手动切换 |
| `GET /api/llm/models?provider=xxx` | 查询 provider 的模型列表 |

`GET /api/llm/config` 返回示例：

```json
{
  "activeProvider": "ollama",
  "model": "qwen3:8b",
  "effectiveProvider": "deepseek",
  "effectiveModel": "deepseek-chat",
  "providers": [
    { "name": "ollama", "available": false, "apiKeyConfigured": true },
    { "name": "deepseek", "available": true, "apiKeyConfigured": true }
  ]
}
```

---

## 九、代码地图

| 文件 | 作用 |
|---|---|
| `config/LlmProperties.java` | 多 provider 配置绑定 |
| `config/LlmSettings.java` | 单次请求参数快照（不含日志输出） |
| `config/LlmConfigService.java` | provider 注册、active/effective、手动切换、候选顺序 |
| `config/LlmHealthTracker.java` | 失败计数、阈值、冷却与恢复 |
| `client/DeepSeekClient.java` | OpenAI 兼容调用、故障转移、记录 effective |
| `service/LlmModelCatalog.java` | `/models` 查询与健康探测 |
| `service/LlmHealthChecker.java` | 每 20 秒后台健康检查 |
| `controller/LlmConfigController.java` | `/api/llm/*` 接口 |
| `dto/req/LlmSwitchRequest.java` | 切换请求 DTO |
| `dto/resp/LlmConfigView.java`、`LlmProviderView.java` | 配置视图，不返回 Key |
| `static/index.html`、`app.js`、`style.css` | 顶部模型菜单、红/绿状态、实际生效模型 |

---

## 十、验证记录

### 单元测试

- `DeepSeekClientTest`：6 个用例，覆盖正常调用、工具序列化、重试、401 不重试、Key 缺失、**故障转移与冷却**。
- 全量 `mvn test` 通过。

### 真实演练

1. 临时加入不可达 provider：
   - 请求按 `broken → ollama → deepseek` 自动切换；
   - 最终由 DeepSeek 成功回答。
2. Ollama 实际不可达时：
   - 后台探测提前标记 `available=false`；
   - 首次对话耗时 **1.23 秒**；
   - `/api/llm/config` 显示 `activeProvider=ollama`、`effectiveProvider=deepseek`。
3. 手动切换：
   - 页面点击 Ollama，顶部立即变为 `Ollama · qwen3:8b`；
   - 不需要刷新页面。
4. Key 校验：
   - 不带 Key、带无效 Key 调 `/models` 均返回 401。

---

## 十一、已知限制与后续可选项

1. **运行时选择不持久化**：重启后回到 `llm.active` 配置值。可加数据库表或本地配置文件保存。
2. **`/api/llm/*` 没有鉴权**：本地管理接口。按 `CLAUDE.md` 安全红线，对外部署前必须加用户 Token 校验。
3. **健康检查是“接口级”而非“模型级”**：模型名错误、余额不足、模型不支持 tools 等只能等真实请求失败后发现。
4. **两个 provider 都不可用时**：错误信息目前比较笼统（如 HTTP 401），可以细化成“哪个 provider 的 Key 过期/余额不足”。
5. **后台探测频率**：目前每 20 秒一次。若担心请求配额，可调大到 60 秒或只探测 active provider，代价是故障发现和恢复变慢。
6. **多 provider 扩展与 `CLAUDE.md` 的冲突**：`CLAUDE.md` 的技术栈写的是“DeepSeek API”，当前实现扩展了 Ollama 等 OpenAI 兼容 provider。是否保留该扩展需要项目负责人确认。

---

## 十二、关键原则

1. **偏好与实际分离**：`active` 是用户选择，`effective` 是实际成功使用的 provider。
2. **主动探测 + 被动兜底**：后台提前发现服务级故障，真实请求仍保留故障转移。
3. **健康检查不花 token**：只调 `/models`，不调生成接口。
4. **快速切换**：有备用时每个 provider 只试 1 次，连接超时 2 秒。
5. **自动恢复**：后台探测成功即清除冷却，不需要人工切回。
