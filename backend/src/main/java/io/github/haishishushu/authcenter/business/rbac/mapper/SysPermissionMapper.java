package io.github.haishishushu.authcenter.business.rbac.mapper;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.haishishushu.authcenter.business.rbac.entity.SysPermission;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 权限表 Mapper。 */
@Mapper
public interface SysPermissionMapper extends BaseMapper<SysPermission> {

    /** 查询指定权限编码，供目录同步执行新增或更新。 */
    @Select({
            "<script>",
            "SELECT id, app_id, permission_code, permission_name, module, description,",
            "catalog_managed, catalog_state,",
            "create_by, update_by, create_time, update_time FROM sys_permission",
            "WHERE app_id = #{appId} AND permission_code IN",
            "<foreach collection='permissionCodes' item='code' open='(' separator=',' close=')'>",
            "#{code}",
            "</foreach>",
            "</script>"
    })
    List<SysPermission> selectByCodes(
            @Param("appId") long appId,
            @Param("permissionCodes") List<String> permissionCodes);

    /** 把本次完整目录中已不存在的托管权限标记为待下线。 */
    @Update({
            "<script>",
            "UPDATE sys_permission SET catalog_state = 2",
            "WHERE app_id = #{appId} AND catalog_managed = 1 AND catalog_state = 1",
            "AND permission_code NOT IN",
            "<foreach collection='permissionCodes' item='code' open='(' separator=',' close=')'>",
            "#{code}",
            "</foreach>",
            "</script>"
    })
    int markMissingCatalogPermissionsPending(
            @Param("appId") long appId,
            @Param("permissionCodes") List<String> permissionCodes);
}
