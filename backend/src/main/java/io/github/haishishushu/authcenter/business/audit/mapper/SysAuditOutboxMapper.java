package io.github.haishishushu.authcenter.business.audit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.haishishushu.authcenter.business.audit.entity.SysAuditOutbox;
import org.apache.ibatis.annotations.Mapper;

/** 审计 Outbox 表 Mapper。 */
@Mapper
public interface SysAuditOutboxMapper extends BaseMapper<SysAuditOutbox> {
}
