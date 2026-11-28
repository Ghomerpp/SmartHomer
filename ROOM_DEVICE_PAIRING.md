# 房间设备配对码原理

> 记录房间平板/语音盒如何通过 6 位配对码绑定到具体房间，以及各类凭证的有效期区别。
> 相关实现：`RoomDeviceServiceImpl`、`RoomDeviceAuthFilter`、`pair.html`、`room-devices.html`。

---

## 1. 配对码解决什么问题

平板出厂时不知道自己会被装到 501 还是 601。如果只依赖 URL 里的 `?room=501`，任何人都能改成 601 冒充别的房间。

因此设计为：

- 管理员在后台为某台设备生成**一次性配对码**；
- 安装人员在平板上输入配对码，换取**长期设备 Token**；
- 后续所有请求用 Token 识别设备属于哪个房间，URL 和房号都不作为权限依据。

类比：配对码是前台发出的一次性激活码，设备 Token 是激活后长期有效的门卡。

---

## 2. 三种凭证的有效期（不要混淆）

| 凭证 | 有效期 | 作用 | 过期后 |
|---|---|---|---|
| 配对码（6 位数字） | 生成后 **24 小时**，且只能使用一次 | 安装时兑换设备 Token | 未兑换则作废，需管理员重新生成 |
| 设备 Token（`rd_...`） | **没有过期时间** | 平板长期身份凭证 | 一直有效，直到解绑、重新配对或停用 |
| 员工登录会话 | 72 小时 | 员工访问管理后台 | 重新登录 |
| 住客偏好确认链接 | 72 小时 | 住客确认偏好 | 后台重新生成 |

**24 小时只限制配对码本身，不会在 24 小时后断开房间连接。**

房间 AI 是否可用由另外两个条件决定：

1. 平板持有有效设备 Token；
2. 当前房间存在 `guest_stay.status = 'IN_HOUSE'` 的入住记录。

---

## 3. 数据模型

`sql/room_device.sql` 定义的表：

```sql
CREATE TABLE room_device (
  id                   BIGINT PRIMARY KEY AUTO_INCREMENT,
  hotel_id             BIGINT NOT NULL,
  room_id              BIGINT NOT NULL,
  device_no            VARCHAR(32) NOT NULL,
  device_type          VARCHAR(16) NOT NULL DEFAULT 'TABLET',
  name                 VARCHAR(64),
  token_hash           CHAR(64),        -- SHA-256(设备 Token)
  pair_code_hash       CHAR(64),        -- SHA-256(配对码)
  pair_code_expires_at DATETIME,        -- 配对码过期时间
  status               TINYINT NOT NULL DEFAULT 0, -- 0未配对 1正常 2停用
  last_seen_at         DATETIME,
  paired_at            DATETIME,
  ...
  UNIQUE KEY uk_room_device_no (hotel_id, device_no),
  UNIQUE KEY uk_room_device_token (token_hash),
  UNIQUE KEY uk_room_device_pair_code (pair_code_hash)
);
```

要点：

- 配对码和 Token **都只存哈希**，数据库泄露也拿不到可用凭证；
- `pair_code_hash` 唯一索引，避免两台设备生成相同码；
- 设备通过 `room_id` 关联具体房间。

---

## 4. 生成配对码

入口：管理后台「房间设备」→ 某一行点「配对码」。

`RoomDeviceServiceImpl.generatePairCode()`：

1. 校验当前员工是超级管理员，并校验设备属于其可访问酒店；
2. 设备停用（`status=2`）时拒绝生成；
3. 用 `SecureRandom` 生成 6 位数字，例如 `824619`；
4. 计算 `SHA-256("824619")`，检查唯一索引未被占用，最多重试 5 次；
5. 写入 `pair_code_hash` 和 `pair_code_expires_at = 当前时间 + 24 小时`；
6. 明文只返回给后台页面一次，数据库不保存明文。

有效期常量：

```java
private static final int PAIR_CODE_TTL_HOURS = 24;
```

---

## 5. 平板兑换 Token

安装人员在 `/pair.html` 输入配对码：

```
POST /api/room/pair
{ "code": "824619" }
```

后端的处理顺序（`RoomDeviceServiceImpl.pair()`）：

### 5.1 限流

- Redis Key：`room:pair:fail:{ip}`；
- 同一 IP 5 分钟内失败超过 `PAIR_FAIL_LIMIT = 5` 次，返回 429；
- 成功配对后清除失败计数。

### 5.2 查码

- 对输入做 `SHA-256`；
- 按 `pair_code_hash` 查询设备；
- 校验：设备存在、未过期、未停用。

### 5.3 原子消费配对码

```sql
UPDATE room_device
SET token_hash = :newTokenHash,
    paired_at = NOW(),
    status = 1,
    pair_code_hash = NULL,
    pair_code_expires_at = NULL
WHERE id = :deviceId
  AND pair_code_hash = :inputHash;
```

- 只有影响行数为 1 才算成功；
- 同一个配对码被并发提交时，只有一个请求能成功；
- 成功后配对码立即清空，**不能重复使用**。

### 5.4 生成设备 Token

```java
private String newToken() {
    byte[] bytes = new byte[32];          // 256 位随机数
    RANDOM.nextBytes(bytes);
    return "rd_" + Base64.getUrlEncoder()
            .withoutPadding().encodeToString(bytes);
}
```

- 明文只返回一次，平板存入 `localStorage`；
- 服务端只保存 SHA-256 哈希。

---

## 6. 配对之后如何识别设备

`RoomDeviceAuthFilter` 拦截 `/api/room/**`（`/api/room/pair` 除外）：

1. 读取请求头 `X-Room-Token`；
2. 对 Token 做 SHA-256，查 `token_hash`；
3. 设备不存在、已停用或已解绑 → 401；
4. 正常则把设备身份（deviceId、roomId、roomNo）放入 `RoomDeviceContext`。

因此：

- URL、房号、`device_no` 都不是权限依据；
- 只有 Token 能证明“我是 501 的平板”。

---

## 7. 生命周期

| 操作 | 结果 |
|---|---|
| 正常配对 | 设备获得长期 Token，状态变为正常 |
| 解绑 | 清空 `token_hash` 和 `paired_at`，状态回到未配对，旧平板下次请求 401 |
| 重新配对 | 生成新码，新设备兑换后 `token_hash` 被替换，旧设备立即失效 |
| 停用 | 即使持有 Token 也会被拒绝 |
| 平板清缓存/换设备 | 本地 Token 丢失，需要管理员重新生成配对码 |

---

## 8. 安全设计

| 风险 | 应对 |
|---|---|
| 数据库泄露 | 配对码和 Token 只存哈希 |
| 猜码 | 6 位数字 + 24 小时过期 + IP 限流 |
| 同一个码多设备使用 | 原子 UPDATE 条件消费，成功后码清空 |
| 冒充其他房间 | 服务端只信 Token，不信 URL/房号 |
| Token 被盗 | 后台可解绑；重新配对会替换旧 Token |
| 撞码 | `pair_code_hash` 唯一索引 + 生成重试 |

---

## 9. 常见误解

**误解：24 小时后房间连接会断开。**

正确理解：

- 24 小时是**配对码**的有效期；
- 配对成功后，设备 Token 长期有效；
- 房间 AI 是否可用，由入住记录决定，不由配对码有效期决定。

---

## 10. 如何验证

数据库：

```sql
SELECT id, room_id, device_no, status,
       paired_at, pair_code_expires_at,
       LENGTH(token_hash) AS token_hash_len
FROM room_device
WHERE device_no = '501-TAB';
```

- `token_hash` 为 64 位十六进制字符串，说明已配对；
- `pair_code_hash` 为空，说明配对码已被消费。

Redis：

```
KEYS room:pair:fail:*
TTL  room:pair:fail:<ip>
```

接口：

- `POST /api/room/pair`：兑换配对码；
- `GET /api/room/status`：带 `X-Room-Token` 查询房间是否可用。

---

## 11. 相关文件

后端：

- `src/main/java/com/smarthome/ai/service/impl/RoomDeviceServiceImpl.java`
- `src/main/java/com/smarthome/ai/common/filter/RoomDeviceAuthFilter.java`
- `src/main/java/com/smarthome/ai/common/security/RoomDeviceContext.java`
- `src/main/java/com/smarthome/ai/controller/RoomDeviceController.java`
- `src/main/java/com/smarthome/ai/controller/AdminRoomDeviceController.java`
- `sql/room_device.sql`

前端：

- `src/main/resources/static/pair.html` / `pair.js`
- `src/main/resources/static/room.html` / `room.js`
- `src/main/resources/static/room-devices.html` / `room-devices.js`
