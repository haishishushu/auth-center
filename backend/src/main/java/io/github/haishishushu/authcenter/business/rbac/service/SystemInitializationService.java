package io.github.haishishushu.authcenter.business.rbac.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.haishishushu.authcenter.business.auth.entity.SysApiKey;
import io.github.haishishushu.authcenter.business.auth.mapper.SysApiKeyMapper;
import io.github.haishishushu.authcenter.business.auth.model.ApiKeyScopes;
import io.github.haishishushu.authcenter.business.auth.model.enums.ApiKeyStatus;
import io.github.haishishushu.authcenter.business.auth.service.ApiKeyGenerator;
import io.github.haishishushu.authcenter.business.auth.service.JwtKeyManager;
import io.github.haishishushu.authcenter.business.auth.service.PasswordHasher;
import io.github.haishishushu.authcenter.business.auth.service.SessionService;
import io.github.haishishushu.authcenter.business.rbac.entity.SysApplication;
import io.github.haishishushu.authcenter.business.rbac.entity.SysRole;
import io.github.haishishushu.authcenter.business.rbac.entity.SysSystemConfig;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUser;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUserRole;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysApplicationMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysRoleMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysSystemConfigMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserMapper;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserRoleMapper;
import io.github.haishishushu.authcenter.business.rbac.model.enums.ApplicationStatus;
import io.github.haishishushu.authcenter.business.rbac.model.enums.UserStatus;
import io.github.haishishushu.authcenter.business.support.cache.RedisKeys;
import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import io.github.haishishushu.authcenter.business.support.secret.SecretFileSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 系统首次启动初始化：空数据库时在同一事务内创建保留管理应用、初始
 * 超级管理员、ACTIVE 状态的管理 Key（指纹落库）、ACTIVE_JWT_KID 与
 * SYSTEM_INITIALIZED 标记；管理 Key 明文与 JWT 密钥先原子落盘受限文件。
 * 重复启动不重复初始化，但必须校验 Secret 文件与数据库指纹一致，
 * 任一不满足直接启动失败，禁止静默生成新密钥。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SystemInitializationService {

    /** 保留管理应用编码，初始超级管理员固定归属该应用。 */
    public static final String ADMIN_APP_CODE = "AUTH_CENTER_ADMIN";

    /** 初始超级管理员登录名。 */
    public static final String INITIAL_ADMIN_USERNAME = "admin";

    /** 初始超级管理员密码，仅用于首次初始化和旧默认账号的一次性迁移。 */
    public static final String INITIAL_ADMIN_PASSWORD = "admin";

    /** 上一版本误拼的默认密码，仅用于识别需要升级的存量凭证。 */
    private static final String LEGACY_TYPO_ADMIN_PASSWORD = "amdin";

    /** 旧版本默认管理员登录名，仅用于存量数据库迁移。 */
    private static final String LEGACY_INITIAL_ADMIN_USERNAME = "admin@auth_center";

    /** 系统保留超级管理员角色编码。 */
    public static final String SYSTEM_SUPER_ADMIN_ROLE_CODE = "SYSTEM_SUPER_ADMIN";

    /** 系统保留超级管理员角色名称。 */
    public static final String SYSTEM_SUPER_ADMIN_ROLE_NAME = "系统超级管理员";

    /** 初始化完成标记的配置键。 */
    public static final String INITIALIZED_CONFIG_KEY = "SYSTEM_INITIALIZED";

    /** 默认管理员密码升级完成标记，避免重启时覆盖用户后续主动修改的密码。 */
    public static final String INITIAL_ADMIN_PASSWORD_MIGRATION_CONFIG_KEY =
            "INITIAL_ADMIN_PASSWORD_V2";

    /** 当前活动 JWT 签名密钥的配置键。 */
    public static final String ACTIVE_JWT_KID_CONFIG_KEY = "ACTIVE_JWT_KID";

    private final SysApplicationMapper applicationMapper;
    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysSystemConfigMapper systemConfigMapper;
    private final SysApiKeyMapper apiKeyMapper;
    private final PasswordHasher passwordHasher;
    private final SessionService sessionService;
    private final JwtKeyManager jwtKeyManager;
    private final ApiKeyGenerator apiKeyGenerator;
    private final SecretFileSupport secretFileSupport;
    private final AuthCenterProperties properties;
    private final ObjectMapper objectMapper;

    /**
     * 启动时执行：未初始化则完成一次性初始化；已初始化则执行
     * 管理 Key 指纹与 JWT 私钥的一致性校验。
     */
    @Transactional
    public void initializeIfAbsent() {
        // 注意：此处 selectCount 是 check-then-act 模式，多实例同时空库启动时存在竞态，
        // 并发初始化依赖 config_key 唯一约束兜底（仅一个实例插入 SYSTEM_INITIALIZED 成功，
        // 其余实例事务回滚、启动失败，重启后走已初始化校验分支），单实例部署为预期形态，
        // 因此不引入分布式锁。
        boolean initialized = systemConfigMapper.selectCount(Wrappers.<SysSystemConfig>lambdaQuery()
                .eq(SysSystemConfig::getConfigKey, INITIALIZED_CONFIG_KEY)) > 0;
        if (initialized) {
            verifyExistingInstallation();
            ensureSystemSuperAdminAuthorization();
            return;
        }
        initializeFreshInstallation();
    }

    /**
     * 读取当前活动 JWT kid；未初始化完成时返回 null。
     *
     * @return 活动 kid
     */
    public String activeJwtKid() {
        SysSystemConfig config = systemConfigMapper.selectOne(Wrappers.<SysSystemConfig>lambdaQuery()
                .eq(SysSystemConfig::getConfigKey, ACTIVE_JWT_KID_CONFIG_KEY));
        return config == null ? null : config.getConfigValue();
    }

    /**
     * 空数据库首次初始化：先准备 Secret 文件，再在同一事务写全部记录。
     */
    private void initializeFreshInstallation() {
        // JWT 密钥目录为空时生成新密钥对（口令文件缺失时先生成口令）。
        Map<String, com.nimbusds.jose.jwk.RSAKey> keys = jwtKeyManager.loadOrInitialize();
        String activeKid = keys.keySet().iterator().next();

        // 管理 Key：文件已由上次未完成初始化生成时复用，否则生成并原子落盘。
        String adminApiKey = ensureAdminApiKeyFile();

        SysApplication adminApp = new SysApplication();
        adminApp.setAppCode(ADMIN_APP_CODE);
        adminApp.setAppName("Auth Center 管理应用");
        adminApp.setStatus(ApplicationStatus.ACTIVE);
        adminApp.setDescription("保留管理应用，承载超级管理员与管理 Key");
        applicationMapper.insert(adminApp);

        SysUser admin = new SysUser();
        admin.setUsername(INITIAL_ADMIN_USERNAME);
        admin.setPasswordHash(passwordHasher.hash(INITIAL_ADMIN_PASSWORD));
        admin.setAppId(adminApp.getId());
        admin.setStatus(UserStatus.ACTIVE);
        userMapper.insert(admin);

        ensureSystemSuperAdminAuthorization();

        // 首次初始化的保留管理 Key 是唯一例外：文件先行落盘，事务内以 ACTIVE 落库。
        SysApiKey adminKey = new SysApiKey();
        adminKey.setAppId(adminApp.getId());
        adminKey.setName("保留管理 Key（系统初始化）");
        adminKey.setKeyHash(RedisKeys.sha256Hex(adminApiKey));
        adminKey.setKeyHint(apiKeyGenerator.hintOf(adminApiKey));
        adminKey.setStatus(ApiKeyStatus.ACTIVE);
        adminKey.setScopes(toScopesJson(ApiKeyScopes.ADMIN_API));
        adminKey.setActivatedAt(LocalDateTime.ofInstant(java.time.Instant.now(), ZoneOffset.UTC));
        adminKey.setVersion(1L);
        apiKeyMapper.insert(adminKey);

        insertConfig(ACTIVE_JWT_KID_CONFIG_KEY, activeKid);
        insertConfig(INITIALIZED_CONFIG_KEY, "true");
        log.info("Fresh installation completed: admin app, initial admin, admin key and JWT kid persisted");
    }

    /**
     * 已初始化重启：管理 Key 文件必须存在、权限受限且指纹与数据库一致；
     * ACTIVE_JWT_KID 对应私钥必须存在；任一不满足启动失败。
     */
    private void verifyExistingInstallation() {
        Path adminKeyFile = Path.of(properties.getSecrets().getAdminApiKeyFile());
        try {
            if (!Files.exists(adminKeyFile)) {
                throw new IllegalStateException("数据库已初始化但管理 Key 文件缺失，启动失败");
            }
            if (!secretFileSupport.isPermissionRestricted(adminKeyFile)) {
                throw new IllegalStateException("管理 Key 文件权限过宽，启动失败");
            }
            String adminApiKey = secretFileSupport.read(adminKeyFile);
            String fingerprint = RedisKeys.sha256Hex(adminApiKey);
            SysApiKey stored = apiKeyMapper.selectOne(Wrappers.<SysApiKey>lambdaQuery()
                    .eq(SysApiKey::getKeyHash, fingerprint));
            if (stored == null) {
                throw new IllegalStateException("管理 Key 文件指纹与数据库记录不一致，启动失败");
            }
        } catch (IOException exception) {
            throw new IllegalStateException("读取管理 Key 文件失败，启动失败：" + exception.getMessage(), exception);
        }

        jwtKeyManager.loadOrInitialize();
        String activeKid = activeJwtKid();
        if (activeKid == null || jwtKeyManager.key(activeKid) == null) {
            throw new IllegalStateException("活动 JWT 私钥缺失（kid=" + activeKid + "），启动失败");
        }
        log.info("Existing installation verified: admin key fingerprint and JWT key material match");
    }

    /**
     * 幂等确保保留角色存在并绑定初始管理员，兼容功能上线前已初始化的数据库。
     */
    private void ensureSystemSuperAdminAuthorization() {
        SysApplication adminApp = applicationMapper.selectOne(Wrappers.<SysApplication>lambdaQuery()
                .eq(SysApplication::getAppCode, ADMIN_APP_CODE));
        if (adminApp == null) {
            throw new IllegalStateException("保留管理应用缺失，启动失败");
        }
        SysUser admin = loadOrMigrateInitialAdmin(adminApp.getId());

        SysRole role = roleMapper.selectOne(Wrappers.<SysRole>lambdaQuery()
                .eq(SysRole::getAppId, adminApp.getId())
                .eq(SysRole::getRoleCode, SYSTEM_SUPER_ADMIN_ROLE_CODE));
        if (role == null) {
            role = new SysRole();
            role.setAppId(adminApp.getId());
            role.setRoleCode(SYSTEM_SUPER_ADMIN_ROLE_CODE);
            role.setRoleName(SYSTEM_SUPER_ADMIN_ROLE_NAME);
            role.setDescription("系统保留角色，允许访问鉴权中台管理接口");
            roleMapper.insert(role);
        } else if (!SYSTEM_SUPER_ADMIN_ROLE_NAME.equals(role.getRoleName())) {
            role.setRoleName(SYSTEM_SUPER_ADMIN_ROLE_NAME);
            roleMapper.updateById(role);
        }

        boolean bound = userRoleMapper.selectCount(Wrappers.<SysUserRole>lambdaQuery()
                .eq(SysUserRole::getUserId, admin.getId())
                .eq(SysUserRole::getRoleId, role.getId())) > 0;
        if (!bound) {
            SysUserRole binding = new SysUserRole();
            binding.setUserId(admin.getId());
            binding.setRoleId(role.getId());
            userRoleMapper.insert(binding);
        }
    }

    /**
     * 加载当前默认管理员；仅当仍使用旧默认账号时执行一次凭证迁移。
     * 迁移会撤销旧会话，防止旧 Cookie 在密码变化后继续访问系统。
     */
    private SysUser loadOrMigrateInitialAdmin(long adminAppId) {
        SysUser current = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getAppId, adminAppId)
                .eq(SysUser::getUsername, INITIAL_ADMIN_USERNAME));
        SysUser legacy = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getAppId, adminAppId)
                .eq(SysUser::getUsername, LEGACY_INITIAL_ADMIN_USERNAME));
        if (current != null && legacy != null) {
            throw new IllegalStateException("新旧默认管理员账号同时存在，启动失败");
        }
        if (current != null) {
            return migrateInitialAdminPasswordIfRequired(current);
        }
        if (legacy == null) {
            throw new IllegalStateException("初始超级管理员缺失，启动失败");
        }

        legacy.setUsername(INITIAL_ADMIN_USERNAME);
        legacy.setPasswordHash(passwordHasher.hash(INITIAL_ADMIN_PASSWORD));
        userMapper.updateById(legacy);
        sessionService.revokeAllForUser(legacy.getId());
        log.info("Legacy initial administrator credentials migrated");
        return migrateInitialAdminPasswordIfRequired(legacy);
    }

    /**
     * 将上一版本误拼的默认密码一次性升级为当前默认密码。
     * 若管理员已经主动改成其他密码，只记录迁移完成，绝不覆盖其凭证。
     */
    private SysUser migrateInitialAdminPasswordIfRequired(SysUser admin) {
        boolean migrated = systemConfigMapper.selectCount(Wrappers.<SysSystemConfig>lambdaQuery()
                .eq(SysSystemConfig::getConfigKey, INITIAL_ADMIN_PASSWORD_MIGRATION_CONFIG_KEY)) > 0;
        if (migrated) {
            return admin;
        }
        if (passwordHasher.matches(LEGACY_TYPO_ADMIN_PASSWORD, admin.getPasswordHash())) {
            admin.setPasswordHash(passwordHasher.hash(INITIAL_ADMIN_PASSWORD));
            userMapper.updateById(admin);
            sessionService.revokeAllForUser(admin.getId());
            log.info("Initial administrator typo password migrated");
        }
        insertConfig(INITIAL_ADMIN_PASSWORD_MIGRATION_CONFIG_KEY, "true");
        return admin;
    }

    /**
     * 确保管理 Key 文件存在：已存在则校验格式后复用，否则生成并原子落盘。
     */
    private String ensureAdminApiKeyFile() {
        Path file = Path.of(properties.getSecrets().getAdminApiKeyFile());
        try {
            if (Files.exists(file)) {
                String existing = secretFileSupport.read(file);
                if (apiKeyGenerator.isWellFormed(existing)) {
                    return existing;
                }
                throw new IllegalStateException("管理 Key 文件格式不合法，启动失败");
            }
            String generated = apiKeyGenerator.generate();
            secretFileSupport.writeAtomically(file, generated);
            return generated;
        } catch (IOException exception) {
            throw new IllegalStateException("管理 Key 文件写入失败，启动失败：" + exception.getMessage(), exception);
        }
    }

    /**
     * 写入系统配置记录。
     */
    private void insertConfig(String key, String value) {
        SysSystemConfig config = new SysSystemConfig();
        config.setConfigKey(key);
        config.setConfigValue(value);
        config.setVersion(1L);
        systemConfigMapper.insert(config);
    }

    /**
     * scopes 转 JSON 数组文本。
     */
    private String toScopesJson(String scope) {
        try {
            return objectMapper.writeValueAsString(new String[]{scope});
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw new IllegalStateException("scopes 序列化失败", exception);
        }
    }
}
