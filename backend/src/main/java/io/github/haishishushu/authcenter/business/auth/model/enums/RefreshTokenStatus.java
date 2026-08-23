package io.github.haishishushu.authcenter.business.auth.model.enums;

import io.github.haishishushu.authcenter.business.support.mybatis.CodedStatus;

/** 刷新令牌状态：sys_refresh_token.status。 */
public enum RefreshTokenStatus implements CodedStatus {

    ACTIVE(1, "有效"),
    USED(2, "已使用"),
    REVOKED(3, "撤销");

    private final int code;
    private final String label;

    RefreshTokenStatus(int code, String label) {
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
