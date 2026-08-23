package io.github.haishishushu.authcenter.business.rbac.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/** 权限表实体。 */
@Getter
@Setter
@TableName("sys_permission")
public class SysPermission {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long appId;

    /** 应用内唯一权限编码，如 order:delete。 */
    private String permissionCode;

    private String permissionName;

    private String module;

    private String description;

    /** 是否由第三方服务上传的权限目录托管：0 为否，1 为是。 */
    private Integer catalogManaged;

    /** 目录状态：1 为有效，2 为待下线。 */
    private Integer catalogState;
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(value = "create_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createTime;

    @TableField(value = "update_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updateTime;
}
