# 登录鉴权后端链路详解

> 本文单独记录员工登录从「提交账号密码」到「Redis 会话建立」的后端实现，便于对照源码学习。
> 前端存储与请求拦截见文末「相关文件」，本文聚焦第 4 节：登录的完整后端链路。
> 代码位置以当前仓库为准，行号可能随改动漂移。

---

## 1. 涉及的核心类

| 层 | 类 | 职责 |
|----|----|------|
| controller | `AuthController` | 暴露 `/api/auth/login`、`/api/auth/me`、`/api/auth/logout` |
| service | `StaffAuthServiceImpl` | 登录编排：查用户 → 校验密码 → 签发会话 |
| common/security | `StaffTokenService` | Redis 会话的签发、校验、注销 |
| common/security | `StaffPrincipal` | 会话中保存的员工身份（record） |
| common/security | `PasswordHasher` | PBKDF2 密码哈希与比对 |
| config | `AuthProperties` | 绑定 `auth.token-ttl-hours` |

---

## 2. 一次登录的时序

```
浏览器                         后端                                        Redis
  |  POST /api/auth/login        |                                           |
  |  {username, password}        |                                           |
  |----------------------------->|                                           |
  |                              | AuthController.login()                    |
  |                              |   └─ StaffAuthServiceImpl.login()         |
  |                              |        ├─ 按 username 查 staff_user (MySQL)|
  |                              |        ├─ PasswordHasher.matches()        |
  |                              |        ├─ 更新 last_login_at (MySQL)      |
  |                              |        └─ StaffTokenService.issue()       |
  |                              |             ├─ SecureRandom 生成 token     |
  |                              |             ├─ StaffPrincipal → JSON       |
  |                              |             └─ SET auth:staff:session:xxx |
  |                              |                EX 259200 ---------------->|
  |  {code:200, token, expiresAt, staff}                                     |
  |<-----------------------------|                                           |
```

---

## 3. 配置：过期时间从哪来

`src/main/java/com/smarthome/ai/config/AuthProperties.java:9`

```java
private int tokenTtlHours = 72;
```

通过 `@ConfigurationProperties(prefix = "auth")` 绑定 `src/main/resources/application.yml:116-118`：

```yaml
auth:
  token-ttl-hours: ${AUTH_TOKEN_TTL_HOURS:72}
```

优先读取环境变量 `AUTH_TOKEN_TTL_HOURS`，未配置时默认 72 小时。改这个值即可调整会话有效期，无需改代码。

---

## 4. 签发会话：StaffTokenService.issue()

`src/main/java/com/smarthome/ai/common/security/StaffTokenService.java:40-52`

```java
public TokenResult issue(StaffUser user) {
    String token = randomToken();
    StaffPrincipal principal = new StaffPrincipal(
            user.getId(), user.getUsername(),
            user.getDisplayName(), user.getRole(), user.getHotelId());

    redisTemplate.opsForValue().set(
            key(token),
            objectMapper.writeValueAsString(principal),
            ttl);

    LocalDateTime expiresAt = LocalDateTime.now().plus(ttl);
    return new TokenResult(token, expiresAt);
}
```

### 4.1 Token 怎么生成

`:81` 处的 `randomToken()`：

```java
byte[] bytes = new byte[32];          // 256 位随机数
RANDOM.nextBytes(bytes);              // SecureRandom，不是 Math.random
return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
```

生成结果是一个约 43 字符的 URL 安全随机串，例如：

```
8yivG6Y6po9QdnDaKIJpSHj3UidvHMy_7-ivdE16rco
```

它不含任何业务信息，只是一个「在 Redis 里查得到就能说明你登录过」的随机钥匙。

### 4.2 Redis 里实际写了什么

Key 前缀定义在 `:25`：

```java
private static final String KEY_PREFIX = "auth:staff:session:";
```

真正写入的键值类似：

```
key   : auth:staff:session:8yivG6Y6po9QdnDaKIJpSHj3UidvHMy_7-ivdE16rco
value : {"staffId":3,"username":"front1","displayName":"前台一号",
         "role":"FRONT_DESK","hotelId":1}
TTL   : 259200 秒（72 小时）
```

对应的 Redis 命令是：

```
SET auth:staff:session:<token> '<json>' EX 259200
```

**过期不是 Java 定时任务做的，而是 Redis 的 Key TTL。**
因此应用重启不会丢会话，3 天后 Redis 自动删除 Key。

### 4.3 为什么 Redis 里没有密码

登录时的密码校验只在这一次请求里完成，会话只需要证明「这个人已经登录过」。
密码本体只保存在 MySQL 的 `staff_user.password_hash` 中（PBKDF2 哈希），
Redis 会话里不存明文密码，也不存密码哈希。

---

## 5. 会话内容：StaffPrincipal

`src/main/java/com/smarthome/ai/common/security/StaffPrincipal.java`

```java
public record StaffPrincipal(
        Long staffId, String username, String displayName,
        String role, Long hotelId) {

    @JsonIgnore
    public boolean isSuperAdmin() {
        return ROLE_SUPER_ADMIN.equals(role);
    }
}
```

### 5.1 为什么 `isSuperAdmin()` 要加 `@JsonIgnore`

Jackson 序列化 record 时会把 5 个构造参数写进 JSON；
它同时还会把 `isSuperAdmin()` 当成一个名为 `superAdmin` 的 Bean 属性一起输出。
反序列化时，record 的构造函数只接受 5 个参数，多出来的 `superAdmin`
会抛出 `UnrecognizedPropertyException`，随后被 `verify()` 的 catch 吞掉并返回 `null`，
表现出来的现象是「Redis 里明明有 Token，却一直校验失败、要求重新登录」。

加 `@JsonIgnore` 后，这个派生属性不参与序列化，问题解决。
这个问题是在 `StaffTokenServiceTest` 的往返测试中暴露出来的。

---

## 6. 登录编排：StaffAuthServiceImpl.login()

`src/main/java/com/smarthome/ai/service/impl/StaffAuthServiceImpl.java:46-66`

```java
// 1. 参数校验
if (!StringUtils.hasText(request.username()) || !StringUtils.hasText(request.password())) {
    throw new BusinessException(ResultCode.PARAM_ERROR, "用户名和密码不能为空");
}

// 2. 按用户名查员工
StaffUser user = staffUserMapper.selectOne(
        new LambdaQueryWrapper<StaffUser>()
                .eq(StaffUser::getUsername, request.username().trim()));

// 3. 账号状态 + 密码哈希比对（PBKDF2）
if (user == null || user.getStatus() == null || user.getStatus() != 1
        || !PasswordHasher.matches(request.password(), user.getPasswordHash())) {
    throw new BusinessException(ResultCode.UNAUTHORIZED, "用户名或密码错误");
}

// 4. 记录最后登录时间
staffUserMapper.update(null, new LambdaUpdateWrapper<StaffUser>()
        .eq(StaffUser::getId, user.getId())
        .set(StaffUser::getLastLoginAt, LocalDateTime.now()));

// 5. 创建 Redis 会话
StaffTokenService.TokenResult token = tokenService.issue(user);

// 6. 返回 token + 过期时间 + 员工信息
log.info("员工登录: staffId={}, username={}, role={}", ...);
return new LoginResponse(token.token(), token.expiresAt(), toView(user));
```

返回给前端的数据结构（`LoginResponse`）：

```json
{
  "code": 200,
  "message": "success",
  "data": {
    "token": "8yivG6Y6po9QdnDaKIJpSHj3UidvHMy_7-ivdE16rco",
    "expiresAt": "2026-11-21T21:39:26",
    "staff": {
      "id": 3,
      "username": "front1",
      "displayName": "前台一号",
      "role": "FRONT_DESK",
      "hotelId": 1
    }
  }
}
```

---

## 7. 登录之后：每次请求如何校验

`src/main/java/com/smarthome/ai/common/filter/StaffAuthFilter.java`

```java
String header = request.getHeader("Authorization");            // Bearer xxx
String token = header.startsWith("Bearer ") ? header.substring(7) : null;
StaffPrincipal principal = tokenService.verify(token);         // 查 Redis
if (principal == null) {
    writeUnauthorized(response);                               // 返回 401
    return;
}
StaffContext.set(principal);                                   // 存入 ThreadLocal
try {
    filterChain.doFilter(request, response);
} finally {
    StaffContext.clear();                                      // 线程复用前必须清理
}
```

`verify()` 的实现只有三步（`StaffTokenService.java:54-67`）：

```java
String json = redisTemplate.opsForValue().get(key(token));  // Redis GET
if (json == null) return null;                              // 不存在 = 过期或已注销
return objectMapper.readValue(json, StaffPrincipal.class);  // JSON → 对象
```

受保护路径由 `PROTECTED_PREFIXES` 定义（`/api/guests`、`/api/staff`、`/api/admin`、`/api/auth/me`）。

`StaffContext` 是 `ThreadLocal`，Controller/Service 可以通过
`StaffContext.requireStaff()` 直接拿到当前员工，不需要每层传递 Token。

---

## 8. 注销：服务端主动失效

`AuthController.java:36` 从 `Authorization` 头取出 Token，
调用 `StaffAuthServiceImpl.logout()` `:69`，最终执行 `StaffTokenService.revoke()`：

```java
redisTemplate.delete(key(token));   // Redis DEL
```

Token 立即失效，即使有人之前复制了它也无法继续使用。
`/api/auth/logout` 故意不放进受保护路径：即使 Token 已失效，注销请求也直接返回成功（幂等）。

---

## 9. 过期后的行为

1. Redis 到达 TTL 自动删除 Key；
2. 之后任何受保护请求 `verify()` 返回 `null`；
3. Filter 返回 401；
4. 前端收到 401 后清除 `localStorage` 中的 Token，跳回登录页。

`localStorage` 本身不会过期，「3 天」完全由服务端 Redis TTL 控制。

---

## 10. 如何验证

### 10.1 接口验证

```bash
# 登录
curl -X POST http://127.0.0.1:8089/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"front1","password":"front123"}'

# 带 Token 查询当前员工
curl http://127.0.0.1:8089/api/auth/me \
  -H "Authorization: Bearer <token>"

# 注销
curl -X POST http://127.0.0.1:8089/api/auth/logout \
  -H "Authorization: Bearer <token>"
```

### 10.2 Redis 验证

```
KEYS  auth:staff:session:*
TTL   auth:staff:session:<token>    # 应约为 259200
GET   auth:staff:session:<token>    # 员工 JSON，无密码
DEL   auth:staff:session:<token>    # 注销后应返回 1，再查 me 应 401
```

### 10.3 单元测试

`src/test/java/com/smarthome/ai/common/security/StaffTokenServiceTest.java`

用 Mockito 模拟 `StringRedisTemplate` 与 `ValueOperations`，底层用 `HashMap` 代替 Redis，
覆盖三个场景：

- `shouldIssueAndVerifyToken`：签发后能校验出正确的员工身份；
- `shouldRejectTamperedOrEmptyToken`：篡改、空串、null 都返回 null；
- `shouldRevokeToken`：注销后原 Token 立即失效。

---

## 11. 设计取舍：无状态签名 vs Redis 会话

| | 旧方案（HMAC 签名 Token） | 新方案（Redis 会话） |
|---|---|---|
| 服务端存储 | 不存 | 每个会话一个 Key |
| 主动注销 | 做不到，只能等过期 | `DEL` 立即失效 |
| 重启影响 | 签名密钥未配置时每次重启随机生成，旧 Token 全部失效 | 会话在 Redis，重启不影响 |
| 请求开销 | 本地验签 | 每次一次 Redis `GET`（本地毫秒级） |
| 依赖 | 无 | Redis 成为登录功能依赖 |

一句话总结：
**校验密码 → 生成随机 Token → Redis 存会话 72h → localStorage 保存 → 每次请求带 Bearer → Filter 查 Redis 认人 → 退出删 Key → 到期自动失效。**

---

## 12. 相关文件清单

后端：

- `src/main/java/com/smarthome/ai/controller/AuthController.java`
- `src/main/java/com/smarthome/ai/service/StaffAuthService.java`
- `src/main/java/com/smarthome/ai/service/impl/StaffAuthServiceImpl.java`
- `src/main/java/com/smarthome/ai/common/security/StaffTokenService.java`
- `src/main/java/com/smarthome/ai/common/security/StaffPrincipal.java`
- `src/main/java/com/smarthome/ai/common/security/StaffContext.java`
- `src/main/java/com/smarthome/ai/common/security/PasswordHasher.java`
- `src/main/java/com/smarthome/ai/common/filter/StaffAuthFilter.java`
- `src/main/java/com/smarthome/ai/config/AuthProperties.java`
- `src/main/resources/application.yml`（`auth:` 段）
- `src/test/java/com/smarthome/ai/common/security/StaffTokenServiceTest.java`

前端（Token 的保存与携带）：

- `src/main/resources/static/frontdesk.js`（登录、写入 localStorage）
- `src/main/resources/static/floorplan.js`（读取 Token、请求头、退出）
- `src/main/resources/static/checkin.js`
- `src/main/resources/static/admin.js`
