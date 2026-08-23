package io.github.haishishushu.authcenter.business.rbac.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/** 应用权限目录最近同步状态与最近成功快照。 */
@Getter
@Setter
@TableName("sys_permission_catalog_sync")
public class SysPermissionCatalogSync {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long appId;

    /** 最近同步状态：1 为成功，2 为失败。 */
    private Integer syncStatus;

    private String serviceVersion;

    private String catalogHash;

    private String catalogPayload;

    private Integer permissionCount;

    private Integer pendingRemovalCount;

    private String lastAttemptVersion;

    private LocalDateTime lastAttemptAt;

    private LocalDateTime lastSuccessAt;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String lastError;

    private Long version;
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(value = "create_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createTime;

    @TableField(value = "update_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updateTime;
}
