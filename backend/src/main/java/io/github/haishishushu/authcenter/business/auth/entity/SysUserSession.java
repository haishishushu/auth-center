package io.github.haishishushu.authcenter.business.auth.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableName;

import io.github.haishishushu.authcenter.business.auth.model.enums.SessionStatus;
import lombok.Getter;
import lombok.Setter;

/** 用户会话表实体；id 为数据库自增主键，sid 为 JWT 中使用的随机会话标识。 */
@Getter
@Setter
@TableName("sys_user_session")
public class SysUserSession {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private byte[] sid;

    private Long userId;

    private Long appId;

    private SessionStatus status;
    /** 登录时确定的 7 天绝对有效期，刷新不得延长。 */
    private LocalDateTime expiresAt;

    private LocalDateTime lastRefreshAt;

    private LocalDateTime revokedAt;

    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(value = "create_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createTime;

    @TableField(value = "update_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updateTime;
}
