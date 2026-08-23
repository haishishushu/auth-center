package io.github.haishishushu.authcenter.business.rbac.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;

/** 用户表 Mapper。 */
@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {
}
