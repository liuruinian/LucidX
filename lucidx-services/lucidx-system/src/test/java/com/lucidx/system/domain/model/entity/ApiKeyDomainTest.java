package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.model.value.UpstreamNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("API-Key / OpenAPI 路由领域规则")
class ApiKeyDomainTest {

    @Test
    @DisplayName("新建默认未绑定、启用、PENDING；绑定/解绑/启停/轮换均保持约束")
    void bindLifecycle() {
        ApiKeyBind bind = ApiKeyBind.create(1L, "ak_demo", "AK:v1:abc", "C001", "客户一",
                "ENTERPRISE", "张三", "13800000000", "a@b.com", "华东", "", "{}");

        assertThat(bind.getBindStatus()).isZero();
        assertThat(bind.getStatus()).isEqualTo(1);
        assertThat(bind.activeForAccess()).isFalse();
        assertThat(bind.getVersion()).isZero();

        OffsetDateTime now = OffsetDateTime.now();
        ApiKeyBind bound = bind.bind(9L, "tester", now);
        assertThat(bound.getBindStatus()).isEqualTo(1);
        assertThat(bound.getUserId()).isEqualTo(9L);
        assertThat(bound.activeForAccess()).isTrue();

        ApiKeyBind rotated = bound.rotateSecret("AK:v1:new");
        assertThat(rotated.getSecretKey()).isEqualTo("AK:v1:new");
        assertThat(rotated.getAppKey()).isEqualTo("ak_demo");

        ApiKeyBind unbound = rotated.unbind("tester", now);
        assertThat(unbound.getBindStatus()).isZero();
        assertThat(unbound.getUserId()).isNull();
        assertThat(unbound.activeForAccess()).isFalse();

        assertThat(unbound.changeStatus(0).activeForAccess()).isFalse();
    }

    @Test
    @DisplayName("非法 AppKey / 客户编码 / 空绑定用户被拒绝")
    void invalidValuesShouldBeRejected() {
        assertThatThrownBy(() -> ApiKeyBind.create(1L, "bad key", "AK:v1:abc", "C001", "客户",
                null, null, null, null, null, null, null))
                .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> ApiKeyBind.create(1L, "ak_demo", "AK:v1:abc", "bad code!", "客户",
                null, null, null, null, null, null, null))
                .isInstanceOf(ServiceException.class);
        ApiKeyBind bind = ApiKeyBind.create(1L, "ak_demo", "AK:v1:abc", "C001", "客户",
                null, null, null, null, null, null, null);
        assertThatThrownBy(() -> bind.bind(0L, "tester", OffsetDateTime.now()))
                .isInstanceOf(ServiceException.class);
    }

    @Test
    @DisplayName("OpenApiRoute 校验方法/路径/上游，禁用或未启用 ACL 不参与同步")
    void routeRules() {
        OpenApiRoute route = OpenApiRoute.create(2L, "user_list", "用户列表", "system", "get",
                "/system/user/page", List.of("api.local"),
                List.of(new UpstreamNode("demo-app", 5678, 1)), "", true, "");
        assertThat(route.getHttpMethod()).isEqualTo("GET");
        assertThat(route.apisixRouteId()).isEqualTo("lucidx_user_list");
        assertThat(route.activeForSync()).isTrue();

        assertThat(route.changeStatus("DISABLED").activeForSync()).isFalse();
        assertThat(route.changeStatus("DISABLED").getSyncStatus()).isEqualTo("PENDING");
        assertThat(route.update("新名称", "system", "POST", "/x", List.of(),
                List.of(new UpstreamNode("demo-app", 5678, 2)), "", false, "").activeForSync()).isFalse();

        assertThatThrownBy(() -> OpenApiRoute.create(3L, "Bad-Key", "x", "", "GET", "/x",
                List.of(), List.of(new UpstreamNode("h", 80, 1)), "", true, ""))
                .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> OpenApiRoute.create(4L, "valid_key", "x", "", "GET", "no-slash",
                List.of(), List.of(new UpstreamNode("h", 80, 1)), "", true, ""))
                .isInstanceOf(ServiceException.class);
    }
}
