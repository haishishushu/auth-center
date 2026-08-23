package io.github.haishishushu.authcenter.business.rbac.model.enums;

import io.github.haishishushu.authcenter.business.support.mybatis.CodedStatus;

/** 用户性别：sys_user.gender。 */
public enum UserGender implements CodedStatus {

    UNKNOWN(0, "未知"),
    MALE(1, "男"),
    FEMALE(2, "女");

    private final int code;
    private final String label;

    UserGender(int code, String label) {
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
