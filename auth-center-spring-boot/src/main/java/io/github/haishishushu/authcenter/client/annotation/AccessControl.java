package io.github.haishishushu.authcenter.client.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明 Controller 或接口方法的访问要求。
 * 未指定 permission 时只验证登录；PUBLIC 模式不校验令牌。
 */
@Documented
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface AccessControl {

    /** 所需权限标识，例如 order:delete；空字符串表示仅需登录。 */
    String permission() default "";

    /** 访问模式。 */
    AccessMode mode() default AccessMode.AUTHENTICATED;
}
