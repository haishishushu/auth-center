package io.github.haishishushu.authcenter.business.rbac.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.haishishushu.authcenter.business.rbac.entity.SysUserRole;
import org.apache.ibatis.annotations.Mapper;

/** 用户-角色关联表 Mapper。 */
@Mapper
public interface SysUserRoleMapper extends BaseMapper<SysUserRole> {
}
