package io.github.haishishushu.authcenter.business.audit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.haishishushu.authcenter.business.audit.entity.SysAuditLog;
import org.apache.ibatis.annotations.Mapper;

/** 审计日志表 Mapper。 */
@Mapper
public interface SysAuditLogMapper extends BaseMapper<SysAuditLog> {
}
