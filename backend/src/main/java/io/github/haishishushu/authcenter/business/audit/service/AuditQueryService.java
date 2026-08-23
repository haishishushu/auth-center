package io.github.haishishushu.authcenter.business.audit.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import io.github.haishishushu.authcenter.business.audit.entity.SysAuditLog;
import io.github.haishishushu.authcenter.business.audit.mapper.SysAuditLogMapper;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditActorType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditEventType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditResult;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditTargetType;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUser;
import io.github.haishishushu.authcenter.business.rbac.mapper.SysUserMapper;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.util.Ipv4Address;
import io.github.haishishushu.authcenter.business.support.web.PageView;
import lombok.RequiredArgsConstructor;

/**
 * 审计日志只读查询：一期不提供修改或单条删除；时间范围、应用、
 * 事件标识、链路标识、应用、事件类型、操作类型、目标类型、结果、请求 IP 与请求方法
 * 全部为可选筛选条件。
 * 对外视图使用自增主键与事件标识，不暴露任何完整凭证字段。
 */
@Service
@RequiredArgsConstructor
public class AuditQueryService {

    private final SysAuditLogMapper auditLogMapper;
    private final SysUserMapper userMapper;

    private static final Set<String> SUPPORTED_REQUEST_METHODS = Set.of(
            "GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS");

    private static final Map<Integer, String> ERROR_MESSAGES = Map.ofEntries(
            Map.entry(40001, "提交内容不符合要求，请检查后重试"),
            Map.entry(40002, "提交的数据格式不正确，请检查后重试"),
            Map.entry(40003, "验证码错误或已过期，请刷新后重试"),
            Map.entry(40004, "当前授权数量已达到上限，请减少后重试"),
            Map.entry(40101, "登录状态无效或缺失，请重新登录"),
            Map.entry(40102, "登录状态已过期，请重新登录"),
            Map.entry(40301, "当前账号没有权限执行此操作"),
            Map.entry(40302, "当前应用已被停用，请联系管理员"),
            Map.entry(40401, "未找到相关数据，可能已被删除"),
            Map.entry(40901, "当前数据已变化，请刷新页面后重试"),
            Map.entry(40902, "同一服务版本的权限目录内容不可变，请提升版本后重试"),
            Map.entry(42901, "操作过于频繁，请稍后再试"),
            Map.entry(50000, "系统暂时异常，请稍后重试"));

    /**
     * 分页查询审计日志。
     *
     * @param fromTime   起始时间（可空，UTC）
     * @param toTime     截止时间（可空，UTC）
     * @param eventId    事件 ID，十六进制精确匹配（可空）
     * @param traceId    链路 ID，精确匹配（可空）
     * @param appId      应用 ID（可空）
     * @param eventType  事件类型（可空）
     * @param actorType  操作类型（可空）
     * @param targetType 目标类型（可空）
     * @param result     执行结果（可空）
     * @param requestIp  请求 IP，精确匹配（可空）
     * @param requestMethod 请求方法（可空）
     * @param page       页码，从 1 开始
     * @param pageSize   每页条数
     * @return 分页审计视图
     */
    public PageView<AuditLogView> query(LocalDateTime fromTime, LocalDateTime toTime, String eventId,
                                        String traceId, Long appId, AuditEventType eventType,
                                        AuditActorType actorType, AuditTargetType targetType, AuditResult result,
                                        String requestIp, String requestMethod, long page, long pageSize) {
        String normalizedRequestIp = Ipv4Address.requireValidOrNull(requestIp);
        Page<SysAuditLog> auditPage = auditLogMapper.selectPage(new Page<>(page, pageSize),
                Wrappers.<SysAuditLog>lambdaQuery()
                        .ge(fromTime != null, SysAuditLog::getOperationTime, fromTime)
                        .le(toTime != null, SysAuditLog::getOperationTime, toTime)
                        .eq(eventId != null && !eventId.isBlank(), SysAuditLog::getEventId, parseEventId(eventId))
                        .eq(traceId != null && !traceId.isBlank(), SysAuditLog::getTraceId, trimToNull(traceId))
                        .eq(appId != null, SysAuditLog::getAppId, appId)
                        .eq(eventType != null, SysAuditLog::getEventType, eventType)
                        .eq(actorType != null, SysAuditLog::getActorType, actorType)
                        .eq(targetType != null, SysAuditLog::getTargetType, targetType)
                        .eq(result != null, SysAuditLog::getResult, result)
                        .eq(normalizedRequestIp != null, SysAuditLog::getRequestIp, normalizedRequestIp)
                        .eq(requestMethod != null && !requestMethod.isBlank(), SysAuditLog::getRequestMethod,
                                normalizeRequestMethod(requestMethod))
                        .orderByDesc(SysAuditLog::getOperationTime));
        Map<Long, String> actorNames = actorNames(auditPage.getRecords());
        return new PageView<>(
                auditPage.getRecords().stream().map(log -> toView(log, actorNames)).toList(),
                auditPage.getCurrent(), auditPage.getSize(), auditPage.getTotal());
    }

    /**
     * 实体转对外视图。
     *
     * @param auditLog 审计日志实体
     * @return 审计视图
     */
    private AuditLogView toView(SysAuditLog auditLog, Map<Long, String> actorNames) {
        return new AuditLogView(
                String.valueOf(auditLog.getId()),
                HexFormat.of().formatHex(auditLog.getEventId()),
                auditLog.getTraceId(),
                auditLog.getEventType() == null ? null : auditLog.getEventType().code(),
                auditLog.getActorType() == null ? null : auditLog.getActorType().code(),
                auditLog.getActorUserId(),
                actorName(auditLog, actorNames),
                auditLog.getAppId(),
                auditLog.getTargetType() == null ? null : auditLog.getTargetType().code(),
                auditLog.getTargetId(),
                auditLog.getRequestMethod(),
                auditLog.getRequestPath(),
                auditLog.getRequestIp(),
                auditLog.getResult() == null ? null : auditLog.getResult().code(),
                auditLog.getErrorCode(),
                errorMessage(auditLog.getErrorCode()),
                auditLog.getBeforeSnapshot(),
                auditLog.getAfterSnapshot(),
                auditLog.getOperationTime() == null ? null
                        : auditLog.getOperationTime().toInstant(ZoneOffset.UTC));
    }

    /**
     * 查询单条审计详情；不暴露任何完整凭证字段。
     *
     * @param auditId 审计 ID（十进制）
     * @return 审计视图
     */
    public AuditLogView detail(String auditId) {
        SysAuditLog auditLog;
        try {
            auditLog = auditLogMapper.selectById(Long.parseLong(auditId));
        } catch (NumberFormatException exception) {
            throw new BusinessException(40001, "参数校验失败", HttpStatus.BAD_REQUEST);
        }
        if (auditLog == null) {
            throw new BusinessException(40401, "资源不存在", HttpStatus.NOT_FOUND);
        }
        return toView(auditLog, actorNames(List.of(auditLog)));
    }

    private Map<Long, String> actorNames(List<SysAuditLog> auditLogs) {
        List<Long> actorUserIds = auditLogs.stream()
                .map(SysAuditLog::getActorUserId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (actorUserIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new LinkedHashMap<>();
        userMapper.selectList(Wrappers.<SysUser>lambdaQuery().in(SysUser::getId, actorUserIds))
                .forEach(user -> names.put(user.getId(), displayName(user)));
        return names;
    }

    private String actorName(SysAuditLog auditLog, Map<Long, String> actorNames) {
        if (auditLog.getActorUserId() != null) {
            return actorNames.getOrDefault(auditLog.getActorUserId(), "已删除用户");
        }
        if (auditLog.getActorType() == AuditActorType.SYSTEM) {
            return "系统";
        }
        if (auditLog.getActorType() == AuditActorType.APPLICATION) {
            return "业务应用";
        }
        return "—";
    }

    private String displayName(SysUser user) {
        return user.getDisplayName() == null || user.getDisplayName().isBlank()
                ? user.getUsername()
                : user.getDisplayName();
    }

    private byte[] parseEventId(String raw) {
        String eventId = trimToNull(raw);
        if (eventId == null) {
            return null;
        }
        if (!eventId.matches("[0-9a-fA-F]{32}")) {
            throw new IllegalArgumentException("事件 ID 格式不正确");
        }
        return HexFormat.of().parseHex(eventId);
    }

    private String normalizeRequestMethod(String raw) {
        String requestMethod = trimToNull(raw);
        if (requestMethod == null) {
            return null;
        }
        String normalized = requestMethod.toUpperCase(Locale.ROOT);
        if (!SUPPORTED_REQUEST_METHODS.contains(normalized)) {
            throw new IllegalArgumentException("请求方法不受支持");
        }
        return normalized;
    }

    private String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String errorMessage(Integer errorCode) {
        if (errorCode == null) {
            return null;
        }
        return ERROR_MESSAGES.getOrDefault(errorCode, "业务处理失败，请查看服务日志");
    }

    /**
     * 审计日志对外视图：时间 ISO 8601 UTC，主键使用十进制。
     *
     * @param id             审计 ID
     * @param eventId        来源事件 ID
     * @param traceId        链路标识
     * @param eventType      事件类型数字码
     * @param actorType      操作者类型数字码
     * @param actorUserId    操作者用户 ID
     * @param actorName      操作用户中文名称
     * @param appId          应用 ID
     * @param targetType     目标类型数字码
     * @param targetId       目标标识
     * @param requestMethod  请求方法
     * @param requestPath    请求路径
     * @param requestIp      请求 IP
     * @param result         结果数字码
     * @param errorCode      稳定错误码
     * @param errorMessage   中文业务错误原因
     * @param beforeSnapshot 变更前摘要
     * @param afterSnapshot  变更后摘要
     * @param operationTime  操作时间（UTC）
     */
    public record AuditLogView(
            String id,
            String eventId,
            String traceId,
            Integer eventType,
            Integer actorType,
            Long actorUserId,
            String actorName,
            Long appId,
            Integer targetType,
            String targetId,
            String requestMethod,
            String requestPath,
            String requestIp,
            Integer result,
            Integer errorCode,
            String errorMessage,
            String beforeSnapshot,
            String afterSnapshot,
            java.time.Instant operationTime
    ) {
    }
}
