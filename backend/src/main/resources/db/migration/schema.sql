-- Auth Center 数据库初始化脚本。
-- 本文件是后端唯一保留的最新完整建表脚本，后端启动时会自动执行。
-- 统一约定：UTF-8、UTC 时间；表和索引定义均可重复执行，字段与约束以当前 auth_center 数据库为准。

-- ---------------------------------------------------------------------
-- 1. 业务应用表
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_application (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    app_code       VARCHAR(50)     NOT NULL COMMENT '应用编码',
    app_name       VARCHAR(100)    NOT NULL COMMENT '应用名称',
    status         TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态：1-启用，2-禁用',
    description    VARCHAR(200)    NULL COMMENT '应用描述',
    create_by      BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '创建用户ID，0表示系统',
    update_by      BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '更新用户ID，0表示系统',
    create_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
    update_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_application_app_code UNIQUE (app_code),
    CONSTRAINT chk_sys_application_status CHECK (status IN (1, 2))
) COMMENT '业务应用表' COLLATE = utf8mb4_0900_as_cs;

-- ---------------------------------------------------------------------
-- 2. 用户表
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user (
    id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    username         VARCHAR(50)     NOT NULL COMMENT '账号',
    display_name     VARCHAR(100)    NULL COMMENT '名称',
    password_hash    VARCHAR(100)    NOT NULL COMMENT '密码哈希',
    app_id           BIGINT UNSIGNED NOT NULL COMMENT '所属业务应用ID',
    avatar_base64    MEDIUMTEXT      NULL COMMENT '头像 Base64 数据（仅 JPG/JPEG、PNG、WebP，原图不超过 10 MB）',
    email_ciphertext VARBINARY(512)  NULL COMMENT '邮箱密文',
    email_nonce      BINARY(12)      NULL COMMENT '邮箱随机值',
    gender           TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '性别：0-未知，1-男，2-女',
    status           TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态：1-启用，2-禁用',
    last_login_at    DATETIME          NULL COMMENT '最近一次成功登录时间（UTC）',
    create_by        BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '创建用户ID，0表示系统',
    update_by        BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '更新用户ID，0表示系统',
    create_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
    update_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_user_app_username UNIQUE (app_id, username),
    CONSTRAINT chk_sys_user_email_pair CHECK (
        (email_ciphertext IS NULL AND email_nonce IS NULL)
        OR (email_ciphertext IS NOT NULL AND email_nonce IS NOT NULL)),
    CONSTRAINT chk_sys_user_gender CHECK (gender IN (0, 1, 2)),
    CONSTRAINT chk_sys_user_status CHECK (status IN (1, 2)),
    INDEX idx_sys_user_app_status (app_id, status)
) COMMENT '用户表' COLLATE = utf8mb4_0900_as_cs;

-- ---------------------------------------------------------------------
-- 3. 角色表
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_role (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    app_id       BIGINT UNSIGNED NOT NULL COMMENT '所属业务应用ID',
    role_code    VARCHAR(50)     NOT NULL COMMENT '角色编码',
    role_name    VARCHAR(50)     NOT NULL COMMENT '角色名称',
    description  VARCHAR(200)    NULL COMMENT '角色描述',
    create_by    BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '创建用户ID，0表示系统',
    update_by    BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '更新用户ID，0表示系统',
    create_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
    update_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_role_app_code UNIQUE (app_id, role_code)
) COMMENT '角色表' COLLATE = utf8mb4_0900_as_cs;

-- ---------------------------------------------------------------------
-- 4. 权限表
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_permission (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    app_id          BIGINT UNSIGNED NOT NULL COMMENT '所属业务应用ID',
    permission_code VARCHAR(100)    NOT NULL COMMENT '权限编码',
    permission_name VARCHAR(50)     NOT NULL COMMENT '权限名称',
    module          VARCHAR(50)     NOT NULL COMMENT '所属模块',
    description     VARCHAR(200)    NULL COMMENT '权限描述',
    catalog_managed TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '是否目录托管：0-否，1-是',
    catalog_state   TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '目录状态：1-有效，2-待下线',
    create_by       BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '创建用户ID，0表示系统',
    update_by       BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '更新用户ID，0表示系统',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_permission_app_code UNIQUE (app_id, permission_code),
    CONSTRAINT chk_sys_permission_catalog_managed CHECK (catalog_managed IN (0, 1)),
    CONSTRAINT chk_sys_permission_catalog_state CHECK (catalog_state IN (1, 2)),
    INDEX idx_sys_permission_catalog_state (app_id, catalog_managed, catalog_state)
) COMMENT '权限表' COLLATE = utf8mb4_0900_as_cs;

-- ---------------------------------------------------------------------
-- 5. 用户-角色关联表
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user_role (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id     BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    role_id     BIGINT UNSIGNED NOT NULL COMMENT '角色ID',
    create_by   BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '创建用户ID，0表示系统',
    update_by   BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '更新用户ID，0表示系统',
    create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
    update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_user_role_user_role UNIQUE (user_id, role_id),
    INDEX idx_sys_user_role_role (role_id)
) COMMENT '用户-角色关联表' COLLATE = utf8mb4_0900_as_cs;

-- ---------------------------------------------------------------------
-- 6. 角色-权限关联表
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_role_permission (
    id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    role_id       BIGINT UNSIGNED NOT NULL COMMENT '角色ID',
    permission_id BIGINT UNSIGNED NOT NULL COMMENT '权限ID',
    create_by     BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '创建用户ID，0表示系统',
    update_by     BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '更新用户ID，0表示系统',
    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
    update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_role_permission_role_permission UNIQUE (role_id, permission_id),
    INDEX idx_sys_role_permission_permission (permission_id)
) COMMENT '角色-权限关联表' COLLATE = utf8mb4_0900_as_cs;

-- ---------------------------------------------------------------------
-- 7. API Key 表
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_api_key (
    id               BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键',
    app_id           BIGINT UNSIGNED  NOT NULL COMMENT '所属业务应用ID',
    name             VARCHAR(100)     NOT NULL COMMENT 'Key名称',
    key_hash         CHAR(64)         NOT NULL COMMENT 'Key哈希',
    key_hint         VARCHAR(32)      NOT NULL COMMENT 'Key提示',
    status           TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态：1-启用，2-禁用',
    scopes           JSON             NULL COMMENT '授权范围',
    last_used_at     DATETIME      NULL COMMENT '最近使用时间（UTC）',
    activated_at     DATETIME      NULL COMMENT '启用时间（UTC）',
    version          BIGINT UNSIGNED  NOT NULL DEFAULT 1 COMMENT '乐观锁版本',
    create_by        BIGINT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '创建用户ID，0表示系统',
    update_by        BIGINT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '更新用户ID，0表示系统',
    create_time      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
    update_time      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_api_key_key_hash UNIQUE (key_hash),
    CONSTRAINT chk_sys_api_key_activated CHECK (status <> 1 OR activated_at IS NOT NULL),
    CONSTRAINT chk_sys_api_key_status CHECK (status IN (1, 2)),
    INDEX idx_sys_api_key_app_status (app_id, status),
    INDEX idx_sys_api_key_unactivated (activated_at, status, create_time)
) COMMENT 'API Key表' COLLATE = utf8mb4_0900_as_cs;

-- ---------------------------------------------------------------------
-- 8. 用户会话表
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user_session (
    id              BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键',
    sid             BINARY(16)       NOT NULL COMMENT '会话唯一标识',
    user_id         BIGINT UNSIGNED  NOT NULL COMMENT '用户ID',
    app_id          BIGINT UNSIGNED  NOT NULL COMMENT '登录应用ID',
    status          TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态：1-有效，2-撤销，3-疑似泄漏',
    expires_at      DATETIME      NOT NULL COMMENT '过期时间（UTC）',
    last_refresh_at DATETIME      NULL COMMENT '最近刷新时间（UTC）',
    revoked_at      DATETIME      NULL COMMENT '撤销时间（UTC）',
    create_by       BIGINT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '创建用户ID，0表示系统',
    update_by       BIGINT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '更新用户ID，0表示系统',
    create_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
    update_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_user_session_sid UNIQUE (sid),
    CONSTRAINT chk_sys_session_status CHECK (status IN (1, 2, 3)),
    INDEX idx_sys_session_user_status (user_id, status),
    INDEX idx_sys_session_app_status (app_id, status),
    INDEX idx_sys_session_expires (status, expires_at)
) COMMENT '用户会话表' COLLATE = utf8mb4_0900_as_cs;

-- ---------------------------------------------------------------------
-- 9. 刷新令牌表
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_refresh_token (
    id             BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键',
    sid            BINARY(16)       NOT NULL COMMENT '所属会话ID',
    token_hash     CHAR(64)          NOT NULL COMMENT '令牌哈希',
    status         TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态：1-有效，2-已使用，3-撤销',
    expires_at     DATETIME      NOT NULL COMMENT '过期时间（UTC）',
    used_at        DATETIME      NULL COMMENT '使用时间（UTC）',
    replaced_by_id BIGINT UNSIGNED  NULL COMMENT '替换后的新令牌ID',
    create_by      BIGINT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '创建用户ID，0表示系统',
    update_by      BIGINT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '更新用户ID，0表示系统',
    create_time    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
    update_time    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_refresh_token_hash UNIQUE (token_hash),
    CONSTRAINT chk_sys_refresh_token_status CHECK (status IN (1, 2, 3)),
    CONSTRAINT chk_sys_refresh_token_used CHECK (status <> 2 OR used_at IS NOT NULL),
    INDEX idx_sys_refresh_token_sid_status (sid, status),
    INDEX idx_sys_refresh_token_expires (status, expires_at)
) COMMENT '刷新令牌表' COLLATE = utf8mb4_0900_as_cs;

-- ---------------------------------------------------------------------
-- 10. 权限目录同步表
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_permission_catalog_sync (
    id                    BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键',
    app_id                BIGINT UNSIGNED  NOT NULL COMMENT '业务应用ID',
    sync_status           TINYINT UNSIGNED NOT NULL COMMENT '状态：1-成功，2-失败',
    service_version       VARCHAR(64)      NULL COMMENT '最近成功的服务版本',
    catalog_hash          CHAR(64)         NULL COMMENT '目录哈希',
    catalog_payload       JSON             NULL COMMENT '目录快照',
    permission_count      INT UNSIGNED     NOT NULL DEFAULT 0 COMMENT '权限数量',
    pending_removal_count INT UNSIGNED     NOT NULL DEFAULT 0 COMMENT '待下线权限数量',
    last_attempt_version  VARCHAR(64)      NULL COMMENT '最近尝试的服务版本',
    last_attempt_at       DATETIME      NOT NULL COMMENT '最近尝试时间（UTC）',
    last_success_at       DATETIME      NULL COMMENT '最近成功时间（UTC）',
    last_error            VARCHAR(500)     NULL COMMENT '最近失败摘要',
    version               BIGINT UNSIGNED  NOT NULL DEFAULT 1 COMMENT '版本号',
    create_by             BIGINT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '创建用户ID，0表示系统',
    update_by             BIGINT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '更新用户ID，0表示系统',
    create_time           DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
    update_time           DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_permission_catalog_sync_app UNIQUE (app_id),
    CONSTRAINT chk_sys_permission_catalog_sync_status CHECK (sync_status IN (1, 2)),
    INDEX idx_sys_permission_catalog_sync_status (sync_status, last_attempt_at)
) COMMENT '权限目录同步表' COLLATE = utf8mb4_0900_as_cs;

-- ---------------------------------------------------------------------
-- 11. 审计日志表
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_audit_log (
    id               BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键',
    event_id         BINARY(16)       NOT NULL COMMENT '事件ID',
    trace_id         VARCHAR(64)      NOT NULL COMMENT '链路ID',
    event_type       TINYINT UNSIGNED NOT NULL COMMENT '事件类型：1-创建，2-更新，3-删除，4-状态变更，5-凭证重置，6-登录成功，7-登录失败，8-访问拒绝，9-权限目录同步，10-系统异常',
    actor_type       TINYINT UNSIGNED NOT NULL COMMENT '操作者类型：1-用户，2-系统，3-业务应用',
    actor_user_id    BIGINT UNSIGNED  NULL COMMENT '操作者用户ID',
    app_id           BIGINT UNSIGNED  NULL COMMENT '所属应用ID',
    target_type      TINYINT UNSIGNED NULL COMMENT '目标类型：1-应用，2-用户，3-角色，4-权限，5-API Key，6-权限目录，7-会话',
    target_id        VARCHAR(64)      NULL COMMENT '目标ID',
    request_method   VARCHAR(10)      NULL COMMENT '请求方法',
    request_path     VARCHAR(255)     NULL COMMENT '请求路径',
    request_ip       VARCHAR(45)      NULL COMMENT '请求IP地址，按 IPv6 兼容长度预留（当前仅记录 IPv4）',
    result           TINYINT UNSIGNED NOT NULL COMMENT '结果：1-成功，2-失败，3-拒绝',
    error_code       INT UNSIGNED     NULL COMMENT '业务错误码',
    before_snapshot  JSON             NULL COMMENT '变更前摘要',
    after_snapshot   JSON             NULL COMMENT '变更后摘要',
    operation_time   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_audit_log_event UNIQUE (event_id),
    CONSTRAINT chk_sys_audit_log_actor_type CHECK (actor_type IN (1, 2, 3)),
    CONSTRAINT chk_sys_audit_log_event_type CHECK (event_type IN (1, 2, 3, 4, 5, 6, 7, 8, 9, 10)),
    CONSTRAINT chk_sys_audit_log_result CHECK (result IN (1, 2, 3)),
    CONSTRAINT chk_sys_audit_log_target_type CHECK (target_type IS NULL OR target_type IN (1, 2, 3, 4, 5, 6, 7)),
    INDEX idx_sys_audit_log_operation_time (operation_time),
    INDEX idx_sys_audit_log_app_operation_time (app_id, operation_time),
    INDEX idx_sys_audit_log_type_operation_time (event_type, operation_time),
    INDEX idx_sys_audit_log_actor_operation_time (actor_user_id, operation_time),
    INDEX idx_sys_audit_log_trace (trace_id)
) COMMENT '审计日志表' COLLATE = utf8mb4_0900_as_cs;

-- ---------------------------------------------------------------------
-- 12. 审计事件投递表
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_audit_outbox (
    id              BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键',
    event_id        BINARY(16)       NOT NULL COMMENT '事件唯一标识',
    event_type      TINYINT UNSIGNED NOT NULL COMMENT '事件类型：1-创建，2-更新，3-删除，4-状态变更，5-凭证重置，6-登录成功，7-登录失败，8-访问拒绝，9-权限目录同步，10-系统异常',
    payload         JSON             NOT NULL COMMENT '事件载荷',
    status          TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态：1-待处理，2-处理中，3-完成，4-失败',
    retry_count     INT UNSIGNED     NOT NULL DEFAULT 0 COMMENT '重试次数',
    next_retry_at   DATETIME      NULL COMMENT '下次重试时间（UTC）',
    locked_by       VARCHAR(64)      NULL COMMENT '处理器标识',
    locked_until    DATETIME      NULL COMMENT '处理租约截止时间（UTC）',
    last_error_code INT UNSIGNED     NULL COMMENT '最近错误码',
    create_by       BIGINT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '创建用户ID，0表示系统',
    update_by       BIGINT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '更新用户ID，0表示系统',
    create_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
    update_time     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_audit_outbox_event UNIQUE (event_id),
    CONSTRAINT chk_sys_audit_outbox_event_type CHECK (event_type IN (1, 2, 3, 4, 5, 6, 7, 8, 9, 10)),
    CONSTRAINT chk_sys_audit_outbox_status CHECK (status IN (1, 2, 3, 4)),
    INDEX idx_sys_audit_outbox_dispatch (status, next_retry_at)
) COMMENT '审计事件投递表' COLLATE = utf8mb4_0900_as_cs;

-- ---------------------------------------------------------------------
-- 13. 系统配置表
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_system_config (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    config_key   VARCHAR(100)    NOT NULL COMMENT '配置项名称（唯一），如 SYSTEM_INITIALIZED、ACTIVE_JWT_KID',
    config_value VARCHAR(500)    NOT NULL COMMENT '配置项内容，存储与配置项名称对应的值，如 true 或 JWT 密钥标识',
    version      BIGINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '乐观锁版本',
    create_by    BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '创建用户ID，0表示系统',
    update_by    BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '更新用户ID，0表示系统',
    create_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（UTC）',
    update_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间（UTC）',
    PRIMARY KEY (id),
    CONSTRAINT uk_sys_system_config_key UNIQUE (config_key)
) COMMENT '系统配置表' COLLATE = utf8mb4_0900_as_cs;

-- 审计记录开关：默认开启；INSERT IGNORE 确保重启与重复执行时不覆盖管理员选择。
INSERT IGNORE INTO sys_system_config (config_key, config_value, version)
VALUES ('AUDIT_LOGGING_ENABLED', 'true', 1);
