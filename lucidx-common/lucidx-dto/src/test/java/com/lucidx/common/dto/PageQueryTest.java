package com.lucidx.common.dto;

import com.lucidx.common.core.constant.LxConstants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("分页查询入参")
class PageQueryTest {

    @Test
    @DisplayName("默认页码与页大小来自常量，不是魔法数字")
    void shouldUseDefaultsFromConstants() {
        PageQuery query = new PageQuery();

        assertThat(query.getPageNum()).isEqualTo(LxConstants.DEFAULT_PAGE_NUM);
        assertThat(query.getPageSize()).isEqualTo(LxConstants.DEFAULT_PAGE_SIZE);
        assertThat(query.getOrderDirection()).isEqualTo("ASC");
    }

    @Test
    @DisplayName("非法页码收敛为 1，超限页大小收敛为上限")
    void shouldClampInvalidValues() {
        PageQuery query = new PageQuery();
        query.setPageNum(-5);
        query.setPageSize(100_000);

        assertThat(query.getPageNum()).isEqualTo(1);
        assertThat(query.getPageSize()).isEqualTo(LxConstants.MAX_PAGE_SIZE);
    }

    @Test
    @DisplayName("页大小为 0 或负数时回落默认值")
    void shouldFallbackWhenPageSizeNotPositive() {
        PageQuery query = new PageQuery();
        query.setPageSize(0);

        assertThat(query.getPageSize()).isEqualTo(LxConstants.DEFAULT_PAGE_SIZE);
    }

    @Test
    @DisplayName("排序方向只接受 ASC/DESC，其余一律 ASC")
    void shouldNormalizeOrderDirection() {
        PageQuery query = new PageQuery();

        query.setOrderDirection("desc");
        assertThat(query.getOrderDirection()).isEqualTo("DESC");

        query.setOrderDirection("drop table");
        assertThat(query.getOrderDirection()).isEqualTo("ASC");
    }

    @Test
    @DisplayName("offset 用 long 计算，大页码不溢出")
    void offsetShouldNotOverflow() {
        PageQuery query = new PageQuery();
        query.setPageNum(Integer.MAX_VALUE);
        query.setPageSize(LxConstants.MAX_PAGE_SIZE);

        assertThat(query.offset()).isPositive();
        assertThat(query.offset()).isEqualTo((long) (Integer.MAX_VALUE - 1) * LxConstants.MAX_PAGE_SIZE);
    }
}
