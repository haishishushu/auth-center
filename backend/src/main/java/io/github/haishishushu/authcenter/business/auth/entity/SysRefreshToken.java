package io.github.haishishushu.authcenter.business.auth.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableName;

import io.github.haishishushu.authcenter.business.auth.model.enums.RefreshTokenStatus;
import lombok.Getter;
import lombok.Setter;

/** 刷新令牌表实体；id 为数据库自增主键，token_hash 全局唯一。 */
@Getter
@Setter
@TableName("sys_refresh_token")
public class SysRefreshToken {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 所属用户会话。 */
    private byte[] sid;

    /** 完整刷新令牌的 SHA-256 十六进制指纹。 */
    private String tokenHash;

    private RefreshTokenStatus status;
    private LocalDateTime expiresAt;

    private LocalDateTime usedAt;

    /** 轮换后新刷新令牌的数据库主键。 */
    private Long replacedById;

    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(value = "create_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createTime;

    @TableField(value = "update_time", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updateTime;
}
