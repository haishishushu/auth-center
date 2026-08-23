package io.github.haishishushu.authcenter.business.support.context;

import java.util.function.Supplier;

/**
 * 后端建立的可信操作者上下文：create_by / update_by 的唯一来源。
 * 普通管理和个人中心请求在完成三层验证后写入 JWT sub；登录创建会话写入
 * 已通过校验的用户 ID；系统初始化、定时任务和匿名安全事件不设置，固定按 0 处理。
 */
public final class OperatorContext {

    /** 系统与匿名操作者固定数字标识。 */
    public static final long SYSTEM_ACTOR = 0L;

    private static final ThreadLocal<Long> CURRENT = new ThreadLocal<>();

    private OperatorContext() {
    }

    public static Long currentOperatorId() {
        return CURRENT.get();
    }

    public static long currentOperatorIdOrSystem() {
        Long operatorId = CURRENT.get();
        return operatorId == null ? SYSTEM_ACTOR : operatorId;
    }

    /**
     * 由安全过滤器在三层验证通过后记录当前操作者；请求结束必须调用 {@link #clear()}。
     *
     * @param operatorId 已验证用户 ID
     */
    public static void set(long operatorId) {
        CURRENT.set(operatorId);
    }

    public static <T> T runAs(long operatorId, Supplier<T> action) {
        Long previous = CURRENT.get();
        CURRENT.set(operatorId);
        try {
            return action.get();
        } finally {
            restore(previous);
        }
    }

    public static void runAs(long operatorId, Runnable action) {
        Long previous = CURRENT.get();
        CURRENT.set(operatorId);
        try {
            action.run();
        } finally {
            restore(previous);
        }
    }

    public static void clear() {
        CURRENT.remove();
    }

    private static void restore(Long previous) {
        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }
}
