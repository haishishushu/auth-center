package io.github.haishishushu.authcenter.business.audit.service;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.MDC;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.haishishushu.authcenter.business.audit.entity.SysAuditOutbox;
import io.github.haishishushu.authcenter.business.audit.mapper.SysAuditOutboxMapper;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditActorType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditEventType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditResult;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditTargetType;
import io.github.haishishushu.authcenter.business.audit.model.enums.OutboxStatus;
import io.github.haishishushu.authcenter.business.support.context.OperatorContext;
import io.github.haishishushu.authcenter.business.support.util.Ipv4Address;
import io.github.haishishushu.authcenter.business.support.util.UuidCodec;
import io.github.haishishushu.authcenter.business.support.web.RequestTraceFilter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 审计事件记录器：关键管理操作在业务事务内写入唯一 Outbox 事件，
 * 由后台中继任务最终投递到 sys_audit_log。载荷只保存脱敏摘要，
 * 禁止携带密码、完整 API Key、完整 Token 等任何凭证材料。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditEventRecorder {

    private final SysAuditOutboxMapper outboxMapper;
    private final ObjectMapper objectMapper;
    private final AuditLoggingSettingsService auditLoggingSettingsService;

    /**
     * 记录成功事件（省略错误码）。
     *
     * @param eventType  审计核心动作类型
     * @param appId      事件影响的应用 ID（可空）
     * @param targetType 目标类型
     * @param targetId   目标公开标识
     * @param before     脱敏变更前摘要（可空）
     * @param after      脱敏变更后摘要（可空）
     */
    public void recordSuccess(AuditEventType eventType, Long appId, AuditTargetType targetType, String targetId,
                              Map<String, Object> before, Map<String, Object> after) {
        record(eventType, appId, targetType, targetId, AuditResult.SUCCESS, null, before, after);
    }

    /**
     * 记录事件到 Outbox；必须与业务变更位于同一事务才能保证可靠投递。
     *
     * @param eventType  稳定事件类型
     * @param appId      事件影响的应用 ID（可空）
     * @param targetType 目标类型
     * @param targetId   目标公开标识
     * @param result     执行结果
     * @param errorCode  稳定数字错误码（可空）
     * @param before     脱敏变更前摘要（可空）
     * @param after      脱敏变更后摘要（可空）
     */
    public void record(AuditEventType eventType, Long appId, AuditTargetType targetType, String targetId,
                       AuditResult result, Integer errorCode,
                       Map<String, Object> before, Map<String, Object> after) {
        if (!auditLoggingSettingsService.isEnabled()) {
            return;
        }
        SysAuditOutbox outbox = new SysAuditOutbox();
        outbox.setEventId(UuidCodec.randomBytes());
        outbox.setEventType(eventType);
        outbox.setPayload(toPayload(eventType, appId, targetType, targetId, result, errorCode, before, after));
        outbox.setStatus(OutboxStatus.PENDING);
        outbox.setRetryCount(0);
        outboxMapper.insert(outbox);
    }

    /**
     * 组装脱敏载荷：操作者取可信上下文，请求信息取当前 HTTP 请求；
     * 请求 IP 只取服务端实际连接地址，不直接读取可伪造的转发请求头。
     */
    private String toPayload(AuditEventType eventType, Long appId, AuditTargetType targetType, String targetId,
                             AuditResult result, Integer errorCode,
                             Map<String, Object> before, Map<String, Object> after) {
        Map<String, Object> payload = new LinkedHashMap<>();
        Long actorUserId = OperatorContext.currentOperatorId();
        payload.put("eventType", eventType.code());
        payload.put("actorType", actorUserId == null ? AuditActorType.SYSTEM.code() : AuditActorType.USER.code());
        payload.put("actorUserId", actorUserId);
        payload.put("appId", appId);
        payload.put("targetType", targetType.code());
        payload.put("targetId", targetId);
        payload.put("result", result.code());
        if (errorCode != null) {
            payload.put("errorCode", errorCode);
        }
        if (before != null && !before.isEmpty()) {
            payload.put("before", before);
        }
        if (after != null && !after.isEmpty()) {
            payload.put("after", after);
        }
        payload.put("traceId", MDC.get(RequestTraceFilter.TRACE_ID_MDC_KEY));
        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            var request = attributes.getRequest();
            payload.put("requestMethod", HttpMethod.valueOf(request.getMethod()).name());
            payload.put("requestPath", request.getRequestURI());
            String requestIp = Ipv4Address.validOrNull(request.getRemoteAddr());
            if (requestIp != null) {
                payload.put("requestIp", requestIp);
            }
        }
        payload.put("occurredAt", Instant.now().atOffset(ZoneOffset.UTC).toString());
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("审计载荷序列化失败", exception);
        }
    }
}
