package io.github.haishishushu.authcenter.business.auth.model.enums;

import io.github.haishishushu.authcenter.business.support.mybatis.CodedStatus;

/** 用户会话状态：sys_user_session.status。 */
public enum SessionStatus implements CodedStatus {

    ACTIVE(1, "有效"),
    REVOKED(2, "撤销"),
    COMPROMISED(3, "疑似泄漏");

    private final int code;
    private final String label;

    SessionStatus(int code, String label) {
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
