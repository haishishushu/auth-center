package io.github.haishishushu.authcenter.business.support.web;

import java.util.List;
import java.util.function.Function;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

/**
 * 业务层分页视图：把 MyBatis-Plus 分页结果转换为不依赖持久化 Entity
 * 的视图列表，供 api 层直接组装响应，避免 Entity 泄漏到对外协议。
 *
 * @param items    当前页视图数据
 * @param page     当前页码
 * @param pageSize 每页条数
 * @param total    总记录数
 * @param <T>      视图类型
 */
public record PageView<T>(List<T> items, long page, long pageSize, long total) {

    /**
     * 分页实体转视图。
     *
     * @param page  MyBatis-Plus 分页结果
     * @param mapper 实体到视图的转换函数
     * @param <E>   实体类型
     * @param <T>   视图类型
     * @return 分页视图
     */
    public static <E, T> PageView<T> of(Page<E> page, Function<E, T> mapper) {
        return new PageView<>(
                page.getRecords().stream().map(mapper).toList(),
                page.getCurrent(),
                page.getSize(),
                page.getTotal());
    }
}
