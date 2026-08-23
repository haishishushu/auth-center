package io.github.haishishushu.authcenter.business.audit.model.enums;

import io.github.haishishushu.authcenter.business.support.mybatis.CodedStatus;

/** 审计 Outbox 状态：sys_audit_outbox.status。 */
public enum OutboxStatus implements CodedStatus {

    PENDING(1, "待处理"),
    PROCESSING(2, "处理中"),
    DONE(3, "完成"),
    FAILED(4, "失败");

    private final int code;
    private final String label;

    OutboxStatus(int code, String label) {
        this.code = code;
        this.label = label;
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
