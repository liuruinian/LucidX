package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 产品包聚合的纯内存规则。
 */
@DisplayName("产品包聚合")
class ProductPackageTest {

    @Test
    @DisplayName("新建：编码与名称校验，备注归一为空串")
    void createShouldValidateCodeAndName() {
        ProductPackage pkg = ProductPackage.create(1L, "basic_plan", "基础版", null);
        assertThat(pkg.getPackageCode()).isEqualTo("basic_plan");
        assertThat(pkg.getPackageName()).isEqualTo("基础版");
        assertThat(pkg.getRemark()).isEmpty();

        assertThatThrownBy(() -> ProductPackage.create(2L, "Basic", "基础版", ""))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(ErrorCode.PARAM_INVALID.getCode());
        assertThatThrownBy(() -> ProductPackage.create(2L, "basic", " ", ""))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("产品包名称");
        assertThatThrownBy(() -> ProductPackage.create(2L, "basic", "基础版", "x".repeat(501)))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("备注");
    }

    @Test
    @DisplayName("更新资料：编码不可变，名称/备注校验后返回新实例")
    void updateProfileShouldKeepCode() {
        ProductPackage pkg = ProductPackage.create(1L, "basic_plan", "基础版", "旧备注");

        ProductPackage updated = pkg.updateProfile("专业版", "  新备注  ");
        assertThat(updated.getPackageCode()).isEqualTo("basic_plan");
        assertThat(updated.getPackageName()).isEqualTo("专业版");
        assertThat(updated.getRemark()).isEqualTo("新备注");
        assertThat(pkg.getPackageName()).isEqualTo("基础版");

        assertThatThrownBy(() -> pkg.updateProfile("", "x"))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("产品包名称");
    }
}
