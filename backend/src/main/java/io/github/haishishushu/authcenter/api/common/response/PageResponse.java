package io.github.haishishushu.authcenter.api.common.response;

import java.util.List;

/**
 * 分页接口统一响应结构：page 从 1 开始，pageSize 默认 20、最大 100。
 *
 * @param items    当前页数据
 * @param page     当前页码（从 1 开始）
 * @param pageSize 每页条数
 * @param total    总记录数
 * @param <T>      条目类型
 */
public record PageResponse<T>(
        List<T> items,
        long page,
        long pageSize,
        long total
) {

    /**
     * 组装分页响应。
     *
     * @param items    当前页数据
     * @param page     当前页码
     * @param pageSize 每页条数
     * @param total    总记录数
     * @param <T>      条目类型
     * @return 分页响应
     */
    public static <T> PageResponse<T> of(List<T> items, long page, long pageSize, long total) {
        return new PageResponse<>(List.copyOf(items), page, pageSize, total);
    }
}
