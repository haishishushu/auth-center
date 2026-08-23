package io.github.haishishushu.authcenter.business.auth.model.enums;

import io.github.haishishushu.authcenter.business.support.mybatis.CodedStatus;

/** API Key 状态：sys_api_key.status，数据库默认 ACTIVE。 */
public enum ApiKeyStatus implements CodedStatus {

    ACTIVE(1, "启用"),
    DISABLED(2, "禁用");

    private final int code;
    private final String label;

    ApiKeyStatus(int code, String label) {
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
