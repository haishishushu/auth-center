package io.github.haishishushu.authcenter.business.audit.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;

import io.github.haishishushu.authcenter.business.audit.entity.SysAuditOutbox;
import io.github.haishishushu.authcenter.business.audit.mapper.SysAuditOutboxMapper;
import io.github.haishishushu.authcenter.business.audit.model.enums.OutboxStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 审计 Outbox 中继任务：以租约方式批量领取待处理事件并投递到
 * sys_audit_log；event_id 全局唯一约束保证重复投递幂等，失败按
 * 指数退避重试，达到上限标记 FAILED 并告警。任务支持重启补偿：
 * 租约过期的 PROCESSING 事件会被重新领取。单条事件投递事务由
 * {@link AuditOutboxDeliveryService} 独立承载，避免同类自调用导致
 * @Transactional 失效。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditOutboxRelay {

    /** 单轮批量领取上限，避免单事务过大。 */
    private static final int BATCH_SIZE = 100;

    /** 处理租约时长；超时未完成的事件可被重新领取。 */
    private static final java.time.Duration LEASE = java.time.Duration.ofMinutes(2);

    /** 最大重试次数，超过后标记 FAILED。 */
    private static final int MAX_RETRY = 8;

    /** 重试基础退避：2^retry 秒。 */
    private static final int BACKOFF_BASE_SECONDS = 2;

    private final SysAuditOutboxMapper outboxMapper;
    private final AuditOutboxDeliveryService deliveryService;

    /** 每个 Spring 实例使用独立标识，容器 PID 相同也不会混淆租约。 */
    private final String executorId = "relay-" + ProcessHandle.current().pid() + "-"
            + UUID.randomUUID().toString().substring(0, 8);

    /**
     * 周期性投递 Outbox 事件；固定延迟避免上一轮未完成时重入。
     */
    @Scheduled(fixedDelayString = "${auth-center.audit.relay-interval-ms:5000}", initialDelay = 3000)
    public void relay() {
        List<SysAuditOutbox> claimed = claimBatch();
        for (SysAuditOutbox event : claimed) {
            try {
                deliveryService.deliver(event);
            } catch (RuntimeException exception) {
                // 单条失败不中断批次；记录稳定错误码并安排退避。
                log.warn("审计事件投递失败 eventType={} retry={}",
                        event.getEventType(), event.getRetryCount());
                reschedule(event, 50000);
            }
        }
    }

    /**
     * 领取一批到期待处理事件：PENDING 且到达重试时间，或 PROCESSING
     * 但租约已过期（上次执行崩溃留下的悬挂记录）。退避中的 PENDING
     * 事件（next_retry_at 在未来）不会被提前领取。
     *
     * @return 本轮成功领取的事件
     */
    private List<SysAuditOutbox> claimBatch() {
        LocalDateTime now = LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC);
        List<SysAuditOutbox> candidates = outboxMapper.selectList(Wrappers.<SysAuditOutbox>lambdaQuery()
                .and(candidate -> candidate
                        .and(pending -> pending
                                .eq(SysAuditOutbox::getStatus, OutboxStatus.PENDING)
                                .and(due -> due
                                        .isNull(SysAuditOutbox::getNextRetryAt)
                                        .or().le(SysAuditOutbox::getNextRetryAt, now)))
                        .or(stale -> stale
                                .eq(SysAuditOutbox::getStatus, OutboxStatus.PROCESSING)
                                .lt(SysAuditOutbox::getLockedUntil, now)))
                .last("LIMIT " + BATCH_SIZE));
        return candidates.stream()
                .filter(event -> isClaimable(event, now))
                .filter(this::tryLock)
                .toList();
    }

    /**
     * 条件更新抢占租约：仅当事件仍处于可领取状态（PENDING 且到达
     * 重试时间，或 PROCESSING 且租约已过期）时成功，防止并发执行器
     * 抢占未过期租约导致双投递。
     */
    private boolean tryLock(SysAuditOutbox event) {
        // locked_until 为 DATETIME（秒精度）；写入和后续版本比较必须使用同一精度。
        LocalDateTime now = LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC).withNano(0);
        SysAuditOutbox claim = new SysAuditOutbox();
        claim.setStatus(OutboxStatus.PROCESSING);
        claim.setLockedBy(executorId);
        claim.setLockedUntil(now.plus(LEASE));
        int updated = outboxMapper.update(claim, Wrappers.<SysAuditOutbox>lambdaUpdate()
                .eq(SysAuditOutbox::getId, event.getId())
                .and(lockable -> lockable
                        .and(pending -> pending
                                .eq(SysAuditOutbox::getStatus, OutboxStatus.PENDING)
                                .and(due -> due
                                        .isNull(SysAuditOutbox::getNextRetryAt)
                                        .or().le(SysAuditOutbox::getNextRetryAt, now)))
                        .or(stale -> stale
                                .eq(SysAuditOutbox::getStatus, OutboxStatus.PROCESSING)
                                .lt(SysAuditOutbox::getLockedUntil, now))));
        if (updated > 0) {
            event.setStatus(OutboxStatus.PROCESSING);
            event.setLockedBy(executorId);
            event.setLockedUntil(claim.getLockedUntil());
            return true;
        }
        return false;
    }

    /**
     * 投递失败：按指数退避安排下次重试，超过上限标记 FAILED；
     * 仅允许从 PROCESSING 状态转出（避免把 DONE 改回 PENDING），
     * 同时清空租约字段。
     */
    private void reschedule(SysAuditOutbox event, int errorCode) {
        int retryCount = (event.getRetryCount() == null ? 0 : event.getRetryCount()) + 1;
        SysAuditOutbox update = new SysAuditOutbox();
        update.setRetryCount(retryCount);
        update.setLastErrorCode(errorCode);
        if (retryCount >= MAX_RETRY) {
            update.setStatus(OutboxStatus.FAILED);
            log.error("审计事件重试超限标记 FAILED eventType={} retry={}", event.getEventType(), retryCount);
        } else {
            update.setStatus(OutboxStatus.PENDING);
            long backoffSeconds = (long) Math.pow(BACKOFF_BASE_SECONDS, retryCount);
            update.setNextRetryAt(LocalDateTime.ofInstant(
                    Instant.now().plusSeconds(backoffSeconds), ZoneOffset.UTC));
        }
        outboxMapper.update(update, Wrappers.<SysAuditOutbox>lambdaUpdate()
                .set(SysAuditOutbox::getLockedUntil, null)
                .set(SysAuditOutbox::getLockedBy, null)
                .eq(SysAuditOutbox::getId, event.getId())
                .eq(SysAuditOutbox::getStatus, OutboxStatus.PROCESSING)
                .eq(SysAuditOutbox::getLockedBy, event.getLockedBy())
                .eq(SysAuditOutbox::getLockedUntil, event.getLockedUntil()));
    }

    private boolean isClaimable(SysAuditOutbox event, LocalDateTime now) {
        if (event.getStatus() == OutboxStatus.PENDING) {
            return event.getNextRetryAt() == null || !event.getNextRetryAt().isAfter(now);
        }
        return event.getStatus() == OutboxStatus.PROCESSING
                && event.getLockedUntil() != null
                && event.getLockedUntil().isBefore(now);
    }
}
