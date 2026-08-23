package io.github.haishishushu.authcenter.business.audit.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;

import io.github.haishishushu.authcenter.business.rbac.entity.SysSystemConfig;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysSystemConfigMapper;
import lombok.RequiredArgsConstructor;

/**
 * 审计记录开关：配置持久化在系统配置表，默认开启；每次记录事件前读取当前值，
 * 确保后台开关生效后无需重启服务。
 */
@Service
@RequiredArgsConstructor
public class AuditLoggingSettingsService {

    public static final String CONFIG_KEY = "AUDIT_LOGGING_ENABLED";

    private final SysSystemConfigMapper systemConfigMapper;

    /**
     * 查询审计记录是否开启。旧库尚未写入配置时默认开启，避免升级后意外停止审计。
     */
    @Transactional(readOnly = true)
    public boolean isEnabled() {
        SysSystemConfig config = findConfig();
        return config == null || Boolean.parseBoolean(config.getConfigValue());
    }

    /**
     * 更新审计记录开关，并持久化到数据库，服务重启后仍保持该状态。
     *
     * @param enabled true 开启并继续写入审计事件；false 停止创建新的审计事件
     * @return 实际保存后的状态
     */
    @Transactional
    public boolean update(boolean enabled) {
        SysSystemConfig config = findConfig();
        if (config == null) {
            config = new SysSystemConfig();
            config.setConfigKey(CONFIG_KEY);
            config.setConfigValue(Boolean.toString(enabled));
            config.setVersion(1L);
            systemConfigMapper.insert(config);
        } else {
            config.setConfigValue(Boolean.toString(enabled));
            systemConfigMapper.updateById(config);
        }
        return enabled;
    }

    private SysSystemConfig findConfig() {
        return systemConfigMapper.selectOne(Wrappers.<SysSystemConfig>lambdaQuery()
                .eq(SysSystemConfig::getConfigKey, CONFIG_KEY));
    }

    /** 管理接口返回的审计记录开关状态。 */
    public record AuditLoggingSettingsView(boolean enabled) {
    }
}
