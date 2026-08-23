package io.github.haishishushu.authcenter.business.audit.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableName;

import io.github.haishishushu.authcenter.business.audit.model.enums.AuditActorType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditEventType;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditResult;
import io.github.haishishushu.authcenter.business.audit.model.enums.AuditTargetType;
import lombok.Getter;
import lombok.Setter;

/** 审计日志表实体；只允许审计模块插入与按保留策略删除。 */
@Getter
@Setter
@TableName("sys_audit_log")
public class SysAuditLog {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 来源事件 ID，全局唯一，用于幂等。 */
    private byte[] eventId;

    private String traceId;

    /** 审计核心动作类型。 */
    private AuditEventType eventType;

    private AuditActorType actorType;

    private Long actorUserId;

    private Long appId;

    private AuditTargetType targetType;

    /** 目标公开标识，不保存完整凭证。 */
    private String targetId;

    private String requestMethod;

    /** 请求路径，不包含查询参数。 */
    private String requestPath;

    /** 服务端实际连接的请求 IPv4；不直接信任客户端请求头。数据库列按 IPv6 兼容长度预留。 */
    private String requestIp;

    private AuditResult result;
    private Integer errorCode;

    /** 脱敏后的变更前摘要 JSON。 */
    private String beforeSnapshot;

    /** 脱敏后的变更后摘要 JSON。 */
    private String afterSnapshot;

    /** 业务操作实际发生的时间（UTC）。 */
    @TableField(value = "operation_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime operationTime;
}
