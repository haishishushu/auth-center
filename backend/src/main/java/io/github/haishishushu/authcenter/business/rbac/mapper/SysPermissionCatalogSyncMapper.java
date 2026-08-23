package io.github.haishishushu.authcenter.business.rbac.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

import io.github.haishishushu.authcenter.business.rbac.entity.SysPermissionCatalogSync;

/** 权限目录同步状态 Mapper。 */
@Mapper
public interface SysPermissionCatalogSyncMapper extends BaseMapper<SysPermissionCatalogSync> {
}
