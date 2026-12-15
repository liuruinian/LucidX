package com.lucidx.system.domain.service;

import com.lucidx.system.domain.model.entity.ResourceRef;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 写时展开的纯函数规则：这是本域最容易写错、也最值得单测的一段逻辑。
 */
@DisplayName("资源树展开")
class ResourceTreeExpanderTest {

    // 1000 DIR
    //  ├─ 1100 MENU ─ 1101 BUTTON, 1800 API(挂在菜单下)
    //  └─ 1200 MENU ─ 1201 BUTTON
    private static final List<ResourceRef> TREE = List.of(
            node(1000, 0, "DIR"),
            node(1100, 1000, "MENU"),
            node(1101, 1100, "BUTTON"),
            node(1800, 1100, "API"),
            node(1200, 1000, "MENU"),
            node(1201, 1200, "BUTTON"));

    @Test
    @DisplayName("勾选菜单：自身 + 全部子孙，兄弟节点的子孙不受影响")
    void selectingMenuShouldIncludeWholeSubtreeOnly() {
        assertThat(ResourceTreeExpander.expand(TREE, List.of(1100L)))
                .containsExactly(1100L, 1101L, 1800L);
    }

    @Test
    @DisplayName("勾选目录：整棵树")
    void selectingDirShouldIncludeEverything() {
        assertThat(ResourceTreeExpander.expand(TREE, List.of(1000L)))
                .containsExactlyInAnyOrder(1000L, 1100L, 1101L, 1800L, 1200L, 1201L);
    }

    @Test
    @DisplayName("勾选叶子：只有自己")
    void selectingLeafShouldReturnItself() {
        assertThat(ResourceTreeExpander.expand(TREE, List.of(1101L))).containsExactly(1101L);
    }

    @Test
    @DisplayName("重叠勾选去重；不存在的 ID 被忽略")
    void shouldDeduplicateAndIgnoreUnknownIds() {
        Set<Long> expanded = ResourceTreeExpander.expand(TREE, List.of(1100L, 1101L, 9999L));

        assertThat(expanded).containsExactly(1100L, 1101L, 1800L);
    }

    @Test
    @DisplayName("空输入返回空集合，不抛异常")
    void emptyInputShouldReturnEmpty() {
        assertThat(ResourceTreeExpander.expand(TREE, List.of())).isEmpty();
        assertThat(ResourceTreeExpander.expand(TREE, null)).isEmpty();
        assertThat(ResourceTreeExpander.expand(List.of(), List.of(1L))).isEmpty();
    }

    @Test
    @DisplayName("禁用节点仍然展开：授权快照不应该因为节点下线而突然少权限")
    void disabledNodeShouldStillBeExpanded() {
        ResourceRef disabled = new ResourceRef(1102L, 1100L, "BUTTON", "DISABLED");

        assertThat(ResourceTreeExpander.expand(
                List.of(node(1100, 1000, "MENU"), disabled), List.of(1100L)))
                .containsExactly(1100L, 1102L);
    }

    private static ResourceRef node(long id, long parentId, String type) {
        return new ResourceRef(id, parentId, type, "ACTIVE");
    }
}
