package io.github.haishishushu.authcenter.business.auth.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import org.springframework.stereotype.Service;

import io.github.haishishushu.authcenter.business.support.config.AuthCenterProperties;
import io.github.haishishushu.authcenter.business.support.exception.BusinessException;
import io.github.haishishushu.authcenter.business.support.secret.SecretFileSupport;
import lombok.RequiredArgsConstructor;

/**
 * 保留管理 API Key 的服务端 Secret 存储：明文只存在于受限文件，
 * 仅供同源 BFF 在服务端注入请求头使用，不进入数据库、日志或前端。
 */
@Service
@RequiredArgsConstructor
public class AdminApiKeyStore {

    /** 文件内容缓存（内容 + 读取时的 mtime），仅 volatile 引用替换、无共享可变状态。 */
    private record CachedKey(String value, FileTime lastModified) {
    }

    private final AuthCenterProperties properties;
    private final SecretFileSupport secretFileSupport;

    /** 每请求只做一次 stat 对比，mtime 变化才重新读全文，避免热路径反复读磁盘。 */
    private volatile CachedKey cache;

    /**
     * 读取管理 Key 明文；文件缺失时返回 null，由调用方按未配置处理。
     * 内容按文件 mtime 缓存，文件更新后自动重新加载。
     *
     * @return 管理 Key 明文
     */
    public String readAdminApiKey() {
        Path file = Path.of(properties.getSecrets().getAdminApiKeyFile());
        if (!Files.exists(file)) {
            return null;
        }
        try {
            FileTime lastModified = Files.getLastModifiedTime(file);
            CachedKey cached = cache;
            if (cached != null && cached.lastModified().equals(lastModified)) {
                return cached.value();
            }
            String content = secretFileSupport.read(file);
            cache = new CachedKey(content, lastModified);
            return content;
        } catch (IOException exception) {
            throw new BusinessException(50000, "系统内部错误",
                    org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }
}
