package io.github.haishishushu.authcenter.business.audit.model.enums;

import java.util.Arrays;

import io.github.haishishushu.authcenter.business.support.mybatis.CodedStatus;

/** 审计操作目标类型：sys_audit_log.target_type。 */
public enum AuditTargetType implements CodedStatus {

    APPLICATION(1, "应用"),
    USER(2, "用户"),
    ROLE(3, "角色"),
    PERMISSION(4, "权限"),
    API_KEY(5, "API Key"),
    PERMISSION_CATALOG(6, "权限目录"),
    SESSION(7, "会话");

    private final int code;
    private final String label;

    AuditTargetType(int code, String label) {
        this.code = code;
        this.label = label;
    }

    /** 将外部筛选参数转换为枚举；空参数不参与筛选。 */
    public static AuditTargetType fromCode(Integer code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(item -> item.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未定义的审计目标类型"));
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
