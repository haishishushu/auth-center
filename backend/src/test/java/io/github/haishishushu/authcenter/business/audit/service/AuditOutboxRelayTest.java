package io.github.haishishushu.authcenter.business.audit.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.github.haishishushu.authcenter.business.audit.entity.SysAuditOutbox;
import io.github.haishishushu.authcenter.business.audit.mapper.SysAuditOutboxMapper;
import io.github.haishishushu.authcenter.business.audit.model.enums.OutboxStatus;

/** Outbox 多执行器租约隔离测试。 */
@ExtendWith(MockitoExtension.class)
class AuditOutboxRelayTest {

    @Mock
    private SysAuditOutboxMapper outboxMapper;

    @Mock
    private AuditOutboxDeliveryService deliveryService;

    @Test
    void processingEventWithLiveLeaseMustNotBeClaimed() {
        SysAuditOutbox event = new SysAuditOutbox();
        event.setId(1L);
        event.setStatus(OutboxStatus.PROCESSING);
        event.setLockedBy("another-relay");
        event.setLockedUntil(LocalDateTime.now().plusMinutes(1));
        when(outboxMapper.selectList(any())).thenReturn(List.of(event));

        new AuditOutboxRelay(outboxMapper, deliveryService).relay();

        verify(outboxMapper, never()).update(any(), any());
    }
}
