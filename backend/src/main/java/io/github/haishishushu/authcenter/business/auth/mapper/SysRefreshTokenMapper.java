package io.github.haishishushu.authcenter.business.auth.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.github.haishishushu.authcenter.business.auth.entity.SysRefreshToken;
import org.apache.ibatis.annotations.Mapper;

/** 刷新令牌表 Mapper。 */
@Mapper
public interface SysRefreshTokenMapper extends BaseMapper<SysRefreshToken> {
}
