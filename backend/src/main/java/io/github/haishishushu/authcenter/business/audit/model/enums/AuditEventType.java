package io.github.haishishushu.authcenter.business.audit.model.enums;

import java.util.Arrays;

import io.github.haishishushu.authcenter.business.support.mybatis.CodedStatus;

/** 审计核心动作类型：sys_audit_log 与 sys_audit_outbox.event_type。 */
public enum AuditEventType implements CodedStatus {

    CREATE(1, "创建"),
    UPDATE(2, "更新"),
    DELETE(3, "删除"),
    STATUS_CHANGED(4, "状态变更"),
    CREDENTIAL_RESET(5, "凭证重置"),
    LOGIN_SUCCESS(6, "登录成功"),
    LOGIN_FAILURE(7, "登录失败"),
    ACCESS_DENIED(8, "访问拒绝"),
    PERMISSION_CATALOG_SYNC(9, "权限目录同步"),
    SYSTEM_EXCEPTION(10, "系统异常");

    private final int code;
    private final String label;

    AuditEventType(int code, String label) {
        this.code = code;
        this.label = label;
    }

    /** 将外部筛选参数转换为枚举；空参数不参与筛选。 */
    public static AuditEventType fromCode(Integer code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(item -> item.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未定义的审计事件类型"));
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
