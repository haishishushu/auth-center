package io.github.haishishushu.authcenter.business.audit.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.haishishushu.authcenter.business.audit.entity.SysAuditLog;
import io.github.haishishushu.authcenter.business.audit.entity.SysAuditOutbox;
import io.github.haishishushu.authcenter.business.audit.mapper.SysAuditLogMapper;
import io.github.haishishushu.authcenter.business.audit.mapper.SysAuditOutboxMapper;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditActorType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditResult;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditTargetType;
import io.github.haishishushu.authcenter.business.audit.model.enums.OutboxStatus;
import io.github.haishishushu.authcenter.business.support.util.Ipv4Address;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 审计 Outbox 单条投递服务：独立 Spring Bean 保证 @Transactional 经代理
 * 真正生效（写入审计日志与标记 DONE 必须同一事务提交）；event_id 全局
 * 唯一约束保证重复投递幂等。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditOutboxDeliveryService {

    private final SysAuditOutboxMapper outboxMapper;
    private final SysAuditLogMapper auditLogMapper;
    private final ObjectMapper objectMapper;

    /**
     * 投递单条事件：解析载荷写入审计日志并标记完成；公共方法经 Spring
     * 代理调用，事务真实生效。
     *
     * @param event 已领取租约的 Outbox 事件
     */
    @Transactional
    public void deliver(SysAuditOutbox event) {
        JsonNode payload = parse(event);
        SysAuditLog auditLog = new SysAuditLog();
        auditLog.setEventId(event.getEventId());
        auditLog.setTraceId(payload.path("traceId").asText(""));
        auditLog.setEventType(event.getEventType());
        auditLog.setActorType(AuditActorType.fromCode(payload.path("actorType").isMissingNode()
                ? AuditActorType.SYSTEM.code() : payload.path("actorType").asInt()));
        auditLog.setActorUserId(payload.hasNonNull("actorUserId") ? payload.path("actorUserId").asLong() : null);
        auditLog.setAppId(payload.hasNonNull("appId") ? payload.path("appId").asLong() : null);
        auditLog.setTargetType(AuditTargetType.fromCode(payload.path("targetType").isMissingNode()
                || payload.path("targetType").isNull() ? null : payload.path("targetType").asInt()));
        auditLog.setTargetId(payload.path("targetId").asText(null));
        auditLog.setRequestMethod(payload.path("requestMethod").asText(null));
        auditLog.setRequestPath(payload.path("requestPath").asText(null));
        auditLog.setRequestIp(Ipv4Address.validOrNull(payload.path("requestIp").asText(null)));
        auditLog.setResult(AuditResult.fromCode(payload.path("result").isMissingNode()
                ? AuditResult.SUCCESS.code() : payload.path("result").asInt()));
        auditLog.setErrorCode(payload.hasNonNull("errorCode") ? payload.path("errorCode").asInt() : null);
        auditLog.setBeforeSnapshot(payload.path("before").isMissingNode() || payload.path("before").isNull()
                ? null : payload.path("before").toString());
        auditLog.setAfterSnapshot(payload.path("after").isMissingNode() || payload.path("after").isNull()
                ? null : payload.path("after").toString());
        auditLog.setOperationTime(operationTime(payload));
        try {
            auditLogMapper.insert(auditLog);
        } catch (DuplicateKeyException exception) {
            // event_id 已存在：上次投递实际成功，按幂等成功处理。
            log.info("审计事件已投递过，按幂等跳过 eventType={}", event.getEventType());
        }
        markDone(event);
    }

    /**
     * 标记事件完成并清空租约字段。
     */
    private void markDone(SysAuditOutbox event) {
        SysAuditOutbox done = new SysAuditOutbox();
        done.setStatus(OutboxStatus.DONE);
        int updated = outboxMapper.update(done, Wrappers.<SysAuditOutbox>lambdaUpdate()
                .set(SysAuditOutbox::getLockedUntil, null)
                .set(SysAuditOutbox::getLockedBy, null)
                .eq(SysAuditOutbox::getId, event.getId())
                .eq(SysAuditOutbox::getStatus, OutboxStatus.PROCESSING)
                .eq(SysAuditOutbox::getLockedBy, event.getLockedBy())
                .eq(SysAuditOutbox::getLockedUntil, event.getLockedUntil()));
        if (updated == 0) {
            log.warn("审计事件状态更新失败，可能已被其他执行器处理 id={}", event.getId());
        }
    }

    private JsonNode parse(SysAuditOutbox event) {
        try {
            return objectMapper.readTree(event.getPayload());
        } catch (Exception exception) {
            throw new IllegalStateException("审计载荷解析失败", exception);
        }
    }

    /**
     * 将业务请求发生时刻写入审计日志；载荷异常时降级为投递时刻，确保审计不中断。
     */
    private LocalDateTime operationTime(JsonNode payload) {
        String raw = payload.path("occurredAt").asText();
        if (raw.isBlank()) {
            return LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC);
        }
        try {
            return LocalDateTime.ofInstant(Instant.parse(raw), ZoneOffset.UTC);
        } catch (DateTimeParseException exception) {
            log.warn("审计事件发生时间格式无效，使用投递时刻 raw={}", raw);
            return LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC);
        }
    }
}
