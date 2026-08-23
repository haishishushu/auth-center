package io.github.haishishushu.authcenter.business.rbac.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableName;

import io.github.haishishushu.authcenter.business.rbac.model.enums.ApplicationStatus;
import lombok.Getter;
import lombok.Setter;

/** 业务应用表实体。 */
@Getter
@Setter
@TableName("sys_application")
public class SysApplication {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 全局唯一应用编码，创建后不可修改。 */
    private String appCode;

    private String appName;

    private ApplicationStatus status;

    private String description;
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(value = "create_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createTime;

    @TableField(value = "update_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updateTime;
}
