package io.github.haishishushu.authcenter.business.auth.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;

import io.github.haishishushu.authcenter.business.auth.model.enums.ApiKeyStatus;
import lombok.Getter;
import lombok.Setter;

/** API Key 表实体；id 为数据库自增主键，数据库默认状态 ACTIVE。 */
@Getter
@Setter
@TableName("sys_api_key")
public class SysApiKey {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long appId;

    private String name;

    /** 完整 API Key 的 SHA-256 十六进制指纹，全局唯一。 */
    private String keyHash;

    /** 脱敏提示，例如 sk-12ab34cd...90ef。 */
    private String keyHint;

    private ApiKeyStatus status;
    /** 允许调用的功能范围 JSON。 */
    private String scopes;

    private LocalDateTime lastUsedAt;

    private LocalDateTime activatedAt;

    @Version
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
