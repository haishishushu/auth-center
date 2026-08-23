package io.github.haishishushu.authcenter.business.rbac.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableName;

import io.github.haishishushu.authcenter.business.rbac.model.enums.UserStatus;
import io.github.haishishushu.authcenter.business.rbac.model.enums.UserGender;
import lombok.Getter;
import lombok.Setter;

/** 用户表实体；create_time / update_time 只由数据库维护。 */
@Getter
@Setter
@TableName("sys_user")
public class SysUser {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 规范化为小写的应用内唯一登录名。 */
    private String username;

    private String displayName;

    private String passwordHash;

    /** 唯一所属业务应用，创建后不可修改。 */
    private Long appId;

    /** 头像 Data URL Base64，仅保存受支持的图片格式。 */
    private String avatarBase64;

    private byte[] emailCiphertext;

    private byte[] emailNonce;

    private UserGender gender;

    private UserStatus status;

    /** 最近一次成功登录时间（UTC）。 */
    private LocalDateTime lastLoginAt;

    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(value = "create_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createTime;

    @TableField(value = "update_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updateTime;
}
