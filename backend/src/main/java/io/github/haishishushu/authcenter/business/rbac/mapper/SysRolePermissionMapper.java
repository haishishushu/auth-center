package io.github.haishishushu.authcenter.business.rbac.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.haishishushu.authcenter.business.rbac.entity.SysRolePermission;
import org.apache.ibatis.annotations.Mapper;

/** 角色-权限关联表 Mapper。 */
@Mapper
public interface SysRolePermissionMapper extends BaseMapper<SysRolePermission> {
}
