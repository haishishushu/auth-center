# 鉴权中台服务

Auth Center 是一个面向多个业务应用的 RBAC 认证与鉴权中台。当前仓库按统一阶段文档持续开发：

- 第一阶段已完成：工程骨架、统一响应、安全基线与健康检查。
- 第二阶段已完成：Spring SQL 幂等初始化、13 张 `sys_` 表、MyBatis-Plus、数字状态枚举和可信审计填充。
- 第三阶段已完成：系统初始化、保留管理应用、初始超级管理员和 BCrypt 口令基线。
- 第四阶段已完成：Redis、受限 Secret、RS256 双 Token、API Key 三级准入、会话与刷新轮换、认证 API 和权限校验 API。
- 第五阶段已完成：用户、应用、API Key（两阶段启用与轮换）、角色、权限、关联关系（乐观锁版本）和审计管理 API（Outbox 可靠投递）。
- 第六阶段已完成：管理端 BFF 会话——HttpOnly Cookie、4 位图形验证码（HMAC 一次性消费）、CSRF/Origin 防护、管理端 TOTP 安全设置（恢复码）与管理 API Key 服务端注入。

第六至第八阶段将依次交付 BFF 会话（验证码、CSRF、个人 MFA 设置）、Vue 3 管理前端和单机部署运维方案。

## 环境要求

- JDK 21 LTS
- Maven 3.6.3 至 3.x 最新版本
- Docker Desktop（本地开发依赖 MySQL 8 与 Redis 7 由 `docker-compose.yml` 一键启动）

Windows PowerShell 检查命令：

```powershell
java -version
mvn -version
```

两条命令都必须可用，其中 Java 必须显示 21。项目不包含 `mvnw` 或 `mvnw.cmd`，构建环境需要自行安装 Maven 3.x。

## 本地依赖一键启动

根目录 `docker-compose.yml` 的项目名固定为 `auth-center`。在 Docker Desktop 中可以直接启动或停止 `auth-center`，也可以使用命令行：

```powershell
docker compose up -d
docker compose stop
```

默认端口为：

```text
MySQL  127.0.0.1:3307 -> container 3306，数据库 auth_center，root/123456
Redis  127.0.0.1:6379 -> container 6379，密码 123456
```

后端已接入 Spring Boot Docker Compose 支持；在 Docker Desktop 已启动的情况下，直接运行后端时会自动拉起这组依赖，并在后端停止后保留容器运行，方便继续用 Docker Desktop 管理。

## 后端测试与构建

```powershell
cd backend
mvn clean test
mvn clean package
```

集成测试通过 Testcontainers 启动真实 MySQL 8 与 Redis 7 容器（镜像 `mysql:8.0`、`redis:7-alpine`），无需本地预装数据库和缓存；首次运行会自动拉取镜像。测试专用 Secret 文件统一落在 `backend/target/test-secrets`，随 `mvn clean` 清理。

构建成功后，可执行 JAR 位于：

```text
backend/target/auth-center-service-1.0.0.jar
```

## 数据库与持久化

- 表结构统一由唯一脚本 `backend/src/main/resources/db/migration/schema.sql` 交付（13 张 `sys_` 表，含 CHECK 约束与全部索引）；脚本只使用幂等建表语句，不清空或覆盖 MySQL 3307 中的现有数据。
- 状态列统一 `TINYINT UNSIGNED` 数字码，Java 侧枚举实现 `CodedStatus`，经 `CodedEnumTypeHandler` 集中转换，禁止魔法数字。
- `create_time` / `update_time` 只由 MySQL 默认值与 `ON UPDATE CURRENT_TIMESTAMP(3)` 维护，实体层面已通过 `updateStrategy = NEVER` 框架级禁止回写。
- `create_by` / `update_by` 由 `AuditMetaObjectHandler` 从 `OperatorContext` 可信上下文自动填充，未建立上下文时按系统 `0` 落库。

数据库与 Redis 使用 `backend/src/main/resources/application.yml` 中的固定本地配置：MySQL 为 `127.0.0.1:3307/auth_center`、用户名 `root`、密码 `123456`；Redis 为 `127.0.0.1:6379`、密码 `123456`。启动时自动拉起根目录的 Docker Compose。

## 启动后端

```powershell
cd backend
mvn spring-boot:run
```

也可以先打包后直接运行：

```powershell
mvn clean package
java -jar target/auth-center-service-1.0.0.jar
```

默认监听 `8080` 端口，可使用 `SERVER_PORT` 环境变量覆盖。公开端点：

```text
GET http://127.0.0.1:8080/actuator/health/liveness
GET http://127.0.0.1:8080/actuator/health/readiness
GET http://127.0.0.1:8080/.well-known/jwks.json   # JWT 验签公钥（RS256，轮换期新旧并存）
```

## 首次启动与初始账号

空数据库首次启动时在单事务内完成初始化：保留管理应用 `AUTH_CENTER_ADMIN`、初始超级管理员（账号 `admin`，密码 `admin`）、ACTIVE 状态管理 Key（`ADMIN_API` scope，明文原子写入 `data/secrets/admin-api-key`）与 JWT RSA 3072 密钥目录。重复启动校验管理 Key 指纹与 JWT 私钥一致，任一不满足启动失败；旧版默认账号 `admin@auth_center` 或误拼默认密码 `amdin` 会在首次升级启动时迁移为新凭证并撤销旧会话，已主动修改的管理员密码不会被覆盖。

## 认证与权限接口（需 X-API-Key，部分还需 Bearer JWT）

```text
POST /auth/login          登录（应用由 API Key 确定）→ 双 Token
POST /auth/refresh        刷新轮换（Authorization 携带刷新令牌；重放触发会话 COMPROMISED）
POST /auth/logout         登出（验签通过即幂等撤销）
POST /auth/introspect     令牌内省（需 INTROSPECT 或 ADMIN_API scope）
GET/PUT /auth/me          本人信息读写
PUT /auth/password        修改本人密码（成功后撤销全部会话）
POST /permission/check            检查当前主体权限（另需 Bearer JWT）
POST /permission/checkRole        检查当前主体角色
GET  /permission/userPermissions  当前主体全部权限与角色
POST /permission/checkBatch       批量校验（单次最多 100 个）
```

## 第三方服务权限目录同步（需 PERMISSION_SYNC scope）

推荐由 CI/CD 在部署阶段使用专用 API Key 幂等上报权限目录；也可以由第三方服务
启动完成后主动上报一次。应用身份只从
`X-API-Key` 获取，请求不能指定 `appId`，因此不能同步其他应用的权限。同步只会
新增、更新或恢复权限。未上报的托管权限会标记为“待下线”并停止参与鉴权，
不会直接删除，避免破坏现有角色关联。

```http
PUT /internal/permissions/catalog
X-API-Key: <业务应用 API Key>
Content-Type: application/json

{
  "serviceVersion": "1.4.2+build.108",
  "permissions": [
    {
      "permissionCode": "order:read",
      "permissionName": "查询订单",
      "module": "订单管理",
      "description": "允许查询订单列表与详情"
    },
    {
      "permissionCode": "order:delete",
      "permissionName": "删除订单",
      "module": "订单管理",
      "description": "允许删除订单"
    }
  ]
}
```

单次最多同步 500 项；同一请求中权限编码不能重复。同一个 `serviceVersion` 的目录
内容必须保持不变，内容有变化时需要提升版本。目录哈希由中台按规范化后的完整清单
计算。同步失败时保留最近成功目录，并在应用管理中显示预警；管理员可以点击
“重新处理最近快照”，该操作只重放中台快照，不会调用第三方服务。

## 管理接口（需保留管理应用 Key + 超级管理员 Bearer JWT）

```text
GET/POST /admin/users；PUT/DELETE /admin/users/{id}；
PUT /admin/users/{id}/password、/admin/users/{id}/status
GET/POST /admin/apps；GET/PUT/DELETE /admin/apps/{appId}；PUT /admin/apps/{appId}/status
GET /admin/apps/{appId}/permission-catalog；POST /admin/apps/{appId}/permission-catalog/reprocess
GET/POST /admin/apps/{appId}/api-keys；GET/PATCH/DELETE .../{keyId}；
POST .../{keyId}/activate、.../{keyId}/rotate
GET/POST /admin/apps/{appId}/roles；PUT/DELETE .../{roleId}；
GET/PUT .../{roleId}/permissions；DELETE .../{roleId}/permissions/{permissionId}
GET/POST /admin/apps/{appId}/permissions；PUT/DELETE .../{permissionId}
GET/PUT /admin/apps/{appId}/users/{userId}/roles；DELETE .../{roleId}
GET /admin/audit-logs、GET /admin/audit-logs/{auditId}
```

管理操作要求“`ADMIN_API` scope 的保留管理应用 Key + 归属 `AUTH_CENTER_ADMIN` 的超级管理员访问令牌”组合；API Key 创建/轮换默认禁用且明文仅返回一次，确认保存后显式启用；关键变更经审计 Outbox 异步投递到审计日志。

## 管理端 BFF 会话（浏览器专用，HttpOnly Cookie）

```text
GET  /bff/session/csrf        获取匿名 CSRF Token（登录页加载后最先调用）
GET  /bff/session/captcha     4 位图形验证码（Base64 PNG，2 分钟，一次性）
POST /bff/session/login       登录（图形验证码 + 密码，成功后直接建立 Cookie）
POST /bff/session/refresh     从刷新 Cookie 轮换双 Token 并覆盖 Cookie
POST /bff/session/logout      撤销会话并删除全部认证 Cookie（幂等）
GET  /bff/session/me          当前管理员信息
POST /bff/me/mfa/setup        发起 TOTP 绑定（secret 与 otpauth URI 仅返回一次）
POST /bff/me/mfa/confirm      确认启用（密码 + 动态码；恢复码一次性返回）
POST /bff/me/mfa/disable      关闭 MFA（密码 + 动态码/恢复码）
POST /bff/me/mfa/recovery-codes  重置恢复码（旧码全部失效）
```

浏览器请求不带 `X-API-Key`：BFF 在服务端注入保留管理 Key 并覆盖浏览器伪造值；状态变更请求必须携带同源 Origin 与 `X-XSRF-TOKEN`（登录/刷新后轮换）。Cookie 路径固定为 `/api`，Secure 标记固定为关闭。

访问令牌 2 小时、刷新令牌 7 天（`token_use` 严格区分）；请求依次通过“JWT 密码学与类型 → sid 会话 → 主体与应用一致”三层验证。Swagger UI 开发环境默认开启（`/swagger-ui.html`）。

## Secret 规则

本地开发的受限 Secret 文件保存在 `data/secrets`：管理 API Key（`admin-api-key`）、JWT 密钥目录（`jwt/`）、私钥口令（`jwt-key-password`）、PII 密钥环（`pii-keyring`，首次使用时自动生成）。该目录、完整 API Key、JWT 私钥禁止提交到 Git。

生产 Secret 应通过权限受限文件、Docker Secret 或外部 Secret 管理服务提供，不能写入 `application.yml`。

## 文档

正式项目文档统一存放在 `docs`，请从以下入口查看：

- 文档总入口与维护规则：`docs/README.md`
- 产品需求：`docs/requirements/rbac-auth-center-prd.md`
- 分阶段设计、任务和验收：`docs/phases/01-*.md` 至 `docs/phases/08-*.md`

每个阶段只保留一份 Markdown，并在开始编码、完成任务和通过验收时同步更新，禁止再创建内容重复的设计稿和实施计划。
