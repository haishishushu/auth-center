package io.github.haishishushu.authcenter.business.audit.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableName;

import io.github.haishishushu.authcenter.business.audit.model.enums.OutboxStatus;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditEventType;
import lombok.Getter;
import lombok.Setter;

/** 审计 Outbox 表实体；id 为数据库自增主键，eventId 用于跨表幂等。 */
@Getter
@Setter
@TableName("sys_audit_outbox")
public class SysAuditOutbox {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 全局唯一事件标识，供审计日志幂等关联。 */
    private byte[] eventId;

    private AuditEventType eventType;

    /** 已脱敏事件载荷 JSON，不含完整凭证。 */
    private String payload;

    private OutboxStatus status;
    private Integer retryCount;

    private LocalDateTime nextRetryAt;

    /** 任务执行器标识。 */
    private String lockedBy;

    private LocalDateTime lockedUntil;

    /** 稳定数字错误码，不保存敏感异常正文。 */
    private Integer lastErrorCode;

    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(value = "create_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createTime;

    @TableField(value = "update_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updateTime;
}
