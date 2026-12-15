package com.lucidx.common.dto;

import java.io.Serializable;
import java.util.List;

/**
 * 分页结果。
 *
 * <p>{@code records} 在构造时做不可变拷贝，防止调用方拿到内部列表后改写分页结果。</p>
 *
 * @param records  当前页数据
 * @param total    总条数
 * @param pageNum  当前页码
 * @param pageSize 页大小
 * @param <T>      记录类型
 */
public record PageResult<T>(List<T> records, long total, int pageNum, int pageSize) implements Serializable {

    private static final long serialVersionUID = 1L;

    public PageResult {
        records = records == null ? List.of() : List.copyOf(records);
        if (pageNum <= 0) {
            pageNum = 1;
        }
        if (pageSize <= 0) {
            pageSize = 10;
        }
    }

    public static <T> PageResult<T> empty(PageQuery query) {
        return new PageResult<>(List.of(), 0L, query.getPageNum(), query.getPageSize());
    }

    public static <T> PageResult<T> of(List<T> records, long total, PageQuery query) {
        return new PageResult<>(records, total, query.getPageNum(), query.getPageSize());
    }

    public static <T> PageResult<T> of(List<T> records, long total, int pageNum, int pageSize) {
        return new PageResult<>(records, total, pageNum, pageSize);
    }

    /**
     * 总页数；total=0 时返回 0 而不是 1，前端据此显示空状态。
     */
    public long pages() {
        if (total <= 0) {
            return 0L;
        }
        return (total + pageSize - 1) / pageSize;
    }

    public boolean isEmpty() {
        return records.isEmpty();
    }
}
