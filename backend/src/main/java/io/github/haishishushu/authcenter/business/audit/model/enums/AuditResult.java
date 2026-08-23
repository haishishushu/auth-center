package io.github.haishishushu.authcenter.business.audit.model.enums;

import java.util.Arrays;

import io.github.haishishushu.authcenter.business.support.mybatis.CodedStatus;

/** 审计结果：sys_audit_log.result。 */
public enum AuditResult implements CodedStatus {

    SUCCESS(1, "成功"),
    FAILURE(2, "失败"),
    DENIED(3, "拒绝");

    private final int code;
    private final String label;

    AuditResult(int code, String label) {
        this.code = code;
        this.label = label;
    }

    /** 将审计载荷中的结果数字码恢复为枚举。 */
    public static AuditResult fromCode(Integer code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(item -> item.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未定义的审计结果"));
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
