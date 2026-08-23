package io.github.haishishushu.authcenter.business.rbac.model.enums;

import io.github.haishishushu.authcenter.business.support.mybatis.CodedStatus;

/** 业务应用状态：sys_application.status。 */
public enum ApplicationStatus implements CodedStatus {

    ACTIVE(1, "启用"),
    DISABLED(2, "禁用");

    private final int code;
    private final String label;

    ApplicationStatus(int code, String label) {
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
