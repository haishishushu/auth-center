package io.github.haishishushu.authcenter.api.admin;

import org.springframework.http.HttpStatus;

import io.github.haishishushu.authcenter.business.audit.model.enums.AuditResult;
import io.github.haishishushu.authcenter.business.auth.model.enums.ApiKeyStatus;
import io.github.haishishushu.authcenter.business.rbac.model.enums.ApplicationStatus;
import io.github.haishishushu.authcenter.business.rbac.model.enums.UserStatus;
import io.github.haishishushu.authcenter.business.rbac.model.enums.UserGender;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.mybatis.CodedStatus;

/**
 * 管理接口状态数字码转换：接口层使用与数据库一致的数字码，
 * 后端先转换为枚举再执行业务判断；非法数字码统一 40001。
 */
public final class AdminStatusCodes {

    private AdminStatusCodes() {
    }

    /**
     * 数字码转枚举；null 表示未筛选，返回 null。
     *
     * @param codes 全部合法取值
     * @param code  请求中的数字码
     * @param <E>   枚举类型
     * @return 对应枚举；code 为 null 时返回 null
     */
    public static <E extends Enum<E> & CodedStatus> E of(E[] codes, Integer code) {
        if (code == null) {
            return null;
        }
        for (E candidate : codes) {
            if (candidate.code() == code) {
                return candidate;
            }
        }
        throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
    }

    /**
     * 用户状态数字码转枚举。
     *
     * @param code 数字码
     * @return 用户状态
     */
    public static UserStatus userStatus(Integer code) {
        return of(UserStatus.values(), code);
    }

    /**
     * 用户性别数字码转枚举。
     *
     * @param code 性别数字码
     * @return 用户性别
     */
    public static UserGender userGender(Integer code) {
        return of(UserGender.values(), code);
    }

    /**
     * 应用状态数字码转枚举。
     *
     * @param code 数字码
     * @return 应用状态
     */
    public static ApplicationStatus appStatus(Integer code) {
        return of(ApplicationStatus.values(), code);
    }

    /**
     * API Key 状态数字码转枚举。
     *
     * @param code 数字码
     * @return Key 状态
     */
    public static ApiKeyStatus apiKeyStatus(Integer code) {
        return of(ApiKeyStatus.values(), code);
    }

    /**
     * 审计结果数字码转枚举。
     *
     * @param code 数字码
     * @return 审计结果
     */
    public static AuditResult auditResult(Integer code) {
        return of(AuditResult.values(), code);
    }
}
