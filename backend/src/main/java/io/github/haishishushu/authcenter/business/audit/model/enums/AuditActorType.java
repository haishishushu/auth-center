package io.github.haishishushu.authcenter.business.audit.model.enums;

import java.util.Arrays;

import io.github.haishishushu.authcenter.business.support.mybatis.CodedStatus;

/** 审计操作者类型：sys_audit_log.actor_type。 */
public enum AuditActorType implements CodedStatus {

    USER(1, "用户"),
    SYSTEM(2, "系统"),
    APPLICATION(3, "业务应用");

    private final int code;
    private final String label;

    AuditActorType(int code, String label) {
        this.code = code;
        this.label = label;
    }

    /** 将审计载荷中的操作者类型数字码恢复为枚举。 */
    public static AuditActorType fromCode(Integer code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(item -> item.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未定义的审计操作者类型"));
    }

    @Override
    public int code() {
        return code;
    }

    @Override
    public String label() {
        return label;
    }
}
