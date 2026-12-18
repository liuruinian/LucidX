package com.lucidx.common.dto;

import com.lucidx.common.core.constant.LxConstants;
import lombok.Data;

import java.io.Serializable;

/**
 * 分页查询基类：所有列表查询的入参继承它，参数拼装统一在这里收口。
 *
 * <p>页大小在 setter 里就做上下界收敛，避免前端传 {@code pageSize=100000} 把数据库打穿；
 * 排序字段只做格式校验，白名单由各域 Query 自行维护（SQL 注入防线不在这一层）。</p>
 */
@Data
public class PageQuery implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 页码，从 1 开始
     */
    private int pageNum = LxConstants.DEFAULT_PAGE_NUM;

    /**
     * 页大小，上限 {@link LxConstants#MAX_PAGE_SIZE}
     */
    private int pageSize = LxConstants.DEFAULT_PAGE_SIZE;

    /**
     * 排序字段（下划线列名），真正的白名单校验在 Mapper 层
     */
    private String orderBy;

    /**
     * 排序方向：ASC / DESC
     */
    private String orderDirection = "ASC";

    public void setPageNum(int pageNum) {
        this.pageNum = Math.max(pageNum, LxConstants.DEFAULT_PAGE_NUM);
    }

    public void setPageSize(int pageSize) {
        if (pageSize <= 0) {
            this.pageSize = LxConstants.DEFAULT_PAGE_SIZE;
            return;
        }
        this.pageSize = Math.min(pageSize, LxConstants.MAX_PAGE_SIZE);
    }

    public void setOrderDirection(String orderDirection) {
        this.orderDirection = "DESC".equalsIgnoreCase(orderDirection) ? "DESC" : "ASC";
    }

    /**
     * SQL OFFSET，用 long 计算防止大页码时 int 溢出成负数。
     */
    public long offset() {
        return (long) (pageNum - 1) * pageSize;
    }

    public boolean isOrdered() {
        return orderBy != null && !orderBy.isBlank();
    }
}
