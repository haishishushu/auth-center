package io.github.haishishushu.authcenter.business.support.mybatis;

/**
 * 数字状态码契约：所有持久化状态枚举必须实现，集中完成数字码与枚举的转换。
 */
public interface CodedStatus {

    /**
     * 数据库中保存的稳定数字码。
     */
    int code();

    /**
     * 人类可读含义，用于日志与 OpenAPI 描述。
     */
    String label();
}
