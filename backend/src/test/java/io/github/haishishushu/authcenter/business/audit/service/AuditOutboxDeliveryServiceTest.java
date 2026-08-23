package io.github.haishishushu.authcenter.business.audit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;

import io.github.haishishushu.authcenter.business.audit.entity.SysAuditOutbox;
import io.github.haishishushu.authcenter.business.audit.mapper.SysAuditLogMapper;
import io.github.haishishushu.authcenter.business.audit.mapper.SysAuditOutboxMapper;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditEventType;
import io.github.haishishushu.authcenter.business.audit.model.enums.OutboxStatus;

/** Outbox 投递完成时的租约所有权测试。 */
@ExtendWith(MockitoExtension.class)
class AuditOutboxDeliveryServiceTest {

    @Mock private SysAuditOutboxMapper outboxMapper;
    @Mock private SysAuditLogMapper auditLogMapper;

    @BeforeAll
    static void initializeMyBatisMetadata() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), "audit-outbox-test"),
                SysAuditOutbox.class);
    }

    @Test
    void markDoneMustRequireCurrentExecutorOwnership() {
        SysAuditOutbox event = new SysAuditOutbox();
        event.setId(1L);
        event.setEventType(AuditEventType.UPDATE);
        event.setEventId(new byte[16]);
        event.setStatus(OutboxStatus.PROCESSING);
        event.setLockedBy("relay-owner");
        event.setLockedUntil(java.time.LocalDateTime.of(2026, 8, 22, 0, 2));
        event.setPayload("{\"traceId\":\"trace\",\"occurredAt\":\"2026-08-22T00:00:00Z\"}");
        when(outboxMapper.update(any(SysAuditOutbox.class), any())).thenReturn(1);

        new AuditOutboxDeliveryService(outboxMapper, auditLogMapper, new ObjectMapper()).deliver(event);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<SysAuditOutbox>> wrapper = ArgumentCaptor.forClass(Wrapper.class);
        verify(outboxMapper).update(any(SysAuditOutbox.class), wrapper.capture());
        assertThat(wrapper.getValue().getSqlSegment()).contains("locked_by", "locked_until");
    }
}
