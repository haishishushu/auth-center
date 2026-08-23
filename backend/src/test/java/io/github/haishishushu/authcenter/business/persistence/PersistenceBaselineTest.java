package io.github.haishishushu.authcenter.business.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;

import io.github.haishishushu.authcenter.business.auth.entity.SysApiKey;
import io.github.haishishushu.authcenter.business.auth.mapper.SysApiKeyMapper;
import io.github.haishishushu.authcenter.business.auth.model.enums.ApiKeyStatus;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUser;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserMapper;
import io.github.haishishushu.authcenter.business.rbac.model.enums.UserStatus;
import io.github.haishishushu.authcenter.business.rbac.model.enums.UserGender;
import io.github.haishishushu.authcenter.business.support.context.OperatorContext;
import io.github.haishishushu.authcenter.business.support.testinfra.MySqlTestContainer;

/**
 * 第二阶段持久化基线：最新结构脚本、审计字段自动维护、
 * 枚举数字码转换、CHECK 与唯一约束全部在真实 MySQL 8 验证。
 */
@Transactional
class PersistenceBaselineTest extends MySqlTestContainer {

    @Autowired
    private SysUserMapper userMapper;

    @Autowired
    private SysApiKeyMapper apiKeyMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /** 最新结构脚本必须创建全部 13 张 sys_ 业务表。 */
    @Test
    void schemaScriptCreatedAllSysTables() {
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables "
                        + "WHERE table_schema = DATABASE() AND table_name LIKE 'sys\\_%'",
                String.class);
        assertThat(tables).containsExactlyInAnyOrder(
                "sys_application",
                "sys_user",
                "sys_api_key",
                "sys_role",
                "sys_permission",
                "sys_user_role",
                "sys_role_permission",
                "sys_user_session",
                "sys_refresh_token",
                "sys_audit_log",
                "sys_audit_outbox",
                "sys_system_config",
                "sys_permission_catalog_sync");
    }

    /** 全部业务表均以 BIGINT UNSIGNED AUTO_INCREMENT 的 id 作为主键。 */
    @Test
    void allBusinessTablesUseAutoIncrementBigintId() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() AND table_name LIKE 'sys\\_%' "
                        + "AND column_name = 'id' AND column_type = 'bigint unsigned' "
                        + "AND extra LIKE '%auto_increment%'",
                Integer.class);
        assertThat(count).isEqualTo(13);
    }

    /** 插入时 create_time / update_time 由数据库生成且初始一致；更新只推进 update_time。 */
    @Test
    void auditTimestampsMaintainedByDatabaseOnly() throws InterruptedException {
        SysUser user = sampleUser("ts-user");
        userMapper.insert(user);

        SysUser loaded = userMapper.selectById(user.getId());
        assertThat(loaded.getCreateTime()).isNotNull();
        assertThat(loaded.getUpdateTime()).isEqualTo(loaded.getCreateTime());

        // 当前库统一使用 DATETIME（秒级），跨过一个完整秒再验证更新时间推进。
        Thread.sleep(1_100L);
        loaded.setDisplayName("updated-name");
        userMapper.updateById(loaded);

        SysUser reloaded = userMapper.selectById(user.getId());
        assertThat(reloaded.getCreateTime()).isEqualTo(loaded.getCreateTime());
        assertThat(reloaded.getUpdateTime()).isAfter(loaded.getCreateTime());
    }

    /** create_by / update_by 只来自可信操作者上下文；无上下文时按系统 0 落库。 */
    @Test
    void auditOperatorFilledFromTrustedContext() {
        SysUser owned = sampleUser("ctx-user");
        OperatorContext.runAs(7L, () -> userMapper.insert(owned));
        SysUser loadedOwned = userMapper.selectById(owned.getId());
        assertThat(loadedOwned.getCreateBy()).isEqualTo(7L);
        assertThat(loadedOwned.getUpdateBy()).isEqualTo(7L);

        SysUser systemMade = sampleUser("sys-user");
        userMapper.insert(systemMade);
        SysUser loadedSystem = userMapper.selectById(systemMade.getId());
        assertThat(loadedSystem.getCreateBy()).isEqualTo(0L);
        assertThat(loadedSystem.getUpdateBy()).isEqualTo(0L);
    }

    /** 状态枚举按稳定数字码写入并读回一致。 */
    @Test
    void statusEnumRoundTripByStableCode() {
        SysUser user = sampleUser("enum-user");
        user.setStatus(UserStatus.DISABLED);
        userMapper.insert(user);

        Integer storedCode = jdbcTemplate.queryForObject(
                "SELECT status FROM sys_user WHERE id = ?", Integer.class, user.getId());
        assertThat(storedCode).isEqualTo(2);
        assertThat(userMapper.selectById(user.getId()).getStatus()).isEqualTo(UserStatus.DISABLED);
    }

    /** 性别枚举以稳定数字码存储，且数据库拒绝未定义的值。 */
    @Test
    void genderEnumRoundTripAndCheckConstraint() {
        SysUser user = sampleUser("gender-user");
        user.setGender(UserGender.FEMALE);
        userMapper.insert(user);

        Integer storedCode = jdbcTemplate.queryForObject(
                "SELECT gender FROM sys_user WHERE id = ?", Integer.class, user.getId());
        assertThat(storedCode).isEqualTo(2);
        assertThat(userMapper.selectById(user.getId()).getGender()).isEqualTo(UserGender.FEMALE);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO sys_user (username, password_hash, app_id, gender) "
                        + "VALUES ('bad-gender', 'x', 1, 9)"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("Check constraint");
    }

    /** 越界状态必须被数据库 CHECK 拒绝。 */
    @Test
    void checkConstraintRejectsUndefinedStatus() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO sys_user (username, password_hash, app_id, status) "
                        + "VALUES ('bad-status', 'x', 1, 99)"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("Check constraint");
    }

    /** (app_id, username) 唯一约束在数据库层生效。 */
    @Test
    void uniqueConstraintRejectsDuplicateAppUsername() {
        jdbcTemplate.update(
                "INSERT INTO sys_user (username, password_hash, app_id) "
                        + "VALUES ('dup-user', 'x', 100)");
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO sys_user (username, password_hash, app_id) "
                        + "VALUES ('dup-user', 'y', 100)"))
                .isInstanceOf(DuplicateKeyException.class);
    }

    /** API Key 默认启用；删除后记录必须从数据库物理移除。 */
    @Test
    void apiKeyActivationConsistencyEnforced() {
        SysApiKey key = new SysApiKey();
        key.setAppId(1L);
        key.setName("unit-key");
        key.setKeyHash(sha256Hex(UUID.randomUUID().toString()));
        key.setKeyHint("sk-xxxx...xxxx");
        key.setStatus(ApiKeyStatus.ACTIVE);
        key.setActivatedAt(LocalDateTime.now());
        apiKeyMapper.insert(key);
        Long id = key.getId();
        assertThat(id).isPositive();
        Integer defaultStatus = jdbcTemplate.queryForObject(
                "SELECT status FROM sys_api_key WHERE id = ?", Integer.class, id);
        assertThat(defaultStatus).isEqualTo(1);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO sys_api_key (app_id, name, key_hash, key_hint, status) "
                        + "VALUES (1, 'bad-key', ?, 'sk-yyyy...yyyy', 1)",
                sha256Hex(UUID.randomUUID().toString())))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("Check constraint");

        assertThat(apiKeyMapper.delete(Wrappers.<SysApiKey>lambdaQuery()
                .eq(SysApiKey::getId, id))).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_api_key WHERE id = ?", Integer.class, id)).isZero();
        assertThat(apiKeyMapper.selectById(id)).isNull();
    }

    /** 刷新令牌指纹全局唯一。 */
    @Test
    void refreshTokenHashGloballyUnique() {
        String sharedHash = sha256Hex("shared-token");
        jdbcTemplate.update(
                "INSERT INTO sys_refresh_token (sid, token_hash, expires_at) "
                        + "VALUES (?, ?, '2999-01-01 00:00:00')",
                uuidBytes(), sharedHash);
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO sys_refresh_token (sid, token_hash, expires_at) "
                        + "VALUES (?, ?, '2999-01-01 00:00:00')",
                uuidBytes(), sharedHash))
                .isInstanceOf(DuplicateKeyException.class);
    }

    private SysUser sampleUser(String username) {
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash("$2a$12$placeholderhashplaceholderhashplaceholderhash");
        user.setAppId(1L);
        user.setStatus(UserStatus.ACTIVE);
        return user;
    }

    private static byte[] uuidBytes() {
        ByteBuffer buffer = ByteBuffer.allocate(16);
        buffer.putLong(UUID.randomUUID().getMostSignificantBits());
        buffer.putLong(UUID.randomUUID().getLeastSignificantBits());
        return buffer.array();
    }

    private static String sha256Hex(String input) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JDK 缺少 SHA-256 实现", e);
        }
    }
}
