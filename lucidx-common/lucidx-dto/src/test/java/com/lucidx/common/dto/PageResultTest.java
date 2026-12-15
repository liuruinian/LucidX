package com.lucidx.common.dto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("分页结果")
class PageResultTest {

    @Test
    @DisplayName("总页数向上取整")
    void pagesShouldRoundUp() {
        assertThat(PageResult.of(List.of("a"), 21, 1, 10).pages()).isEqualTo(3L);
        assertThat(PageResult.of(List.of("a"), 20, 1, 10).pages()).isEqualTo(2L);
    }

    @Test
    @DisplayName("总数为 0 时页数为 0，便于前端判空")
    void pagesShouldBeZeroWhenTotalIsZero() {
        PageResult<String> result = PageResult.of(List.of(), 0, 1, 10);

        assertThat(result.pages()).isZero();
        assertThat(result.isEmpty()).isTrue();
    }

    @Test
    @DisplayName("records 做不可变拷贝，外部修改源列表不影响结果")
    void recordsShouldBeDefensivelyCopied() {
        List<String> source = new ArrayList<>(List.of("a"));
        PageResult<String> result = PageResult.of(source, 1, 1, 10);

        source.add("b");

        assertThat(result.records()).containsExactly("a");
        assertThatThrownBy(() -> result.records().add("c"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("records 为 null 时退化为空列表")
    void nullRecordsShouldBecomeEmptyList() {
        PageResult<String> result = new PageResult<>(null, 0, 0, 0);

        assertThat(result.records()).isEmpty();
        assertThat(result.pageNum()).isEqualTo(1);
        assertThat(result.pageSize()).isEqualTo(10);
    }

    @Test
    @DisplayName("按 PageQuery 构造时原样带入分页参数")
    void shouldCarryQueryPagingParams() {
        PageQuery query = new PageQuery();
        query.setPageNum(3);
        query.setPageSize(20);

        PageResult<String> result = PageResult.of(List.of("x"), 41, query);

        assertThat(result.pageNum()).isEqualTo(3);
        assertThat(result.pageSize()).isEqualTo(20);
        assertThat(result.pages()).isEqualTo(3L);
    }
}
