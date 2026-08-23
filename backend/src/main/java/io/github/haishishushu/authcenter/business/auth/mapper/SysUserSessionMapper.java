package io.github.haishishushu.authcenter.business.auth.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.haishishushu.authcenter.business.auth.entity.SysUserSession;
import org.apache.ibatis.annotations.Mapper;

/** 用户会话表 Mapper。 */
@Mapper
public interface SysUserSessionMapper extends BaseMapper<SysUserSession> {
}
