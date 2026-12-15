package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 资源节点聚合的纯内存规则。
 */
@DisplayName("资源聚合")
class ResourceTest {

    @Test
    @DisplayName("新建：默认 ACTIVE、visible=true、sortNo=0")
    void createShouldUseDefaults() {
        Resource resource = Resource.create(1L, 0L, "DIR", "T", "demo", "演示", null,
                "/demo", null, "box", null, null, null, null);

        assertThat(resource.active()).isTrue();
        assertThat(resource.isVisible()).isTrue();
        assertThat(resource.getSortNo()).isZero();
        assertThat(resource.getResourceType()).isEqualTo("DIR");
        assertThat(resource.getScope()).isEqualTo("T");
    }

    @Test
    @DisplayName("类型与范围必须合法")
    void typeAndScopeShouldBeValidated() {
        assertThatThrownBy(() -> create("PAGE", "T", "api"))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("资源类型");
        assertThatThrownBy(() -> create("API", "X", "api"))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("资源范围");
    }

    @Test
    @DisplayName("API 资源必须带 httpMethod 与 apiPattern")
    void apiShouldRequireMethodAndPattern() {
        assertThatThrownBy(() -> Resource.create(1L, 0L, "API", "T", "demo:api:x", "X", "demo:list",
                null, null, null, 0, true, null, "/demo/x"))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("httpMethod");
        assertThatThrownBy(() -> Resource.create(1L, 0L, "API", "T", "demo:api:x", "X", "demo:list",
                null, null, null, 0, true, "GET", " "))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("apiPattern");
    }

    @Test
    @DisplayName("编码规则：小写字母开头，允许冒号分段")
    void codeShouldFollowPattern() {
        assertThatThrownBy(() -> create("DIR", "T", "Demo"))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("资源编码");
        assertThatThrownBy(() -> create("DIR", "T", "演示"))
                .isInstanceOf(ServiceException.class);
        assertThat(Resource.create(1L, 0L, "BUTTON", "T", "system:user:create", "新建用户",
                "system:user:create", null, null, null, 1, true, null, null).getPerms())
                .isEqualTo("system:user:create");
    }

    @Test
    @DisplayName("修改：编码/类型/范围不可变，其余可改；perms 传空串等价于清空")
    void updateShouldKeepIdentityFields() {
        Resource resource = create("MENU", "T", "system:user:list");

        Resource updated = resource.update("用户管理（改）", " ", "/system/user2", "system/user2/index",
                "users2", 99, false, null, null, "DISABLED");

        assertThat(updated.getResourceCode()).isEqualTo("system:user:list");
        assertThat(updated.getResourceType()).isEqualTo("MENU");
        assertThat(updated.getScope()).isEqualTo("T");
        assertThat(updated.getResourceName()).isEqualTo("用户管理（改）");
        assertThat(updated.getPerms()).isNull();
        assertThat(updated.getSortNo()).isEqualTo(99);
        assertThat(updated.isVisible()).isFalse();
        assertThat(updated.active()).isFalse();
    }

    @Test
    @DisplayName("平台专属判定")
    void platformOnlyShouldMatchScope() {
        assertThat(create("MENU", "P", "system:tenant:list").platformOnly()).isTrue();
        assertThat(create("MENU", "T", "system:user:list").platformOnly()).isFalse();
    }

    private static Resource create(String type, String scope, String code) {
        return Resource.create(1L, 0L, type, scope, code, "名称", null,
                null, null, null, null, null, null, null);
    }
}
