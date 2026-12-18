package com.lucidx.api.system;

import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.common.core.R;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 契约形状守护：Feign 客户端的命名、路径与返回类型一旦被改歪，直接在这里失败。
 *
 * <p>这些约束用测试固化，是因为它们在运行期才炸、且报错信息很难指向根因：
 * contextId 重名会让启动时 Bean 冲突，路径写错会 404，返回类型裸 T 会让兜底失效。</p>
 */
@DisplayName("系统契约形状")
class FeignContractShapeTest {

    private static final List<Class<?>> CONTRACTS = List.of(
            RemoteTenantService.class, RemoteUserService.class, RemotePermissionService.class, RemoteDataScopeService.class, RemoteFieldPolicyService.class);

    @Test
    @DisplayName("五个契约都指向 lucidx-system 的内部路径")
    void allContractsShouldPointToInternalPathOfSystem() {
        CONTRACTS.forEach(contract -> {
            FeignClient client = contract.getAnnotation(FeignClient.class);
            assertThat(client).as("%s 必须标注 @FeignClient", contract.getSimpleName()).isNotNull();
            assertThat(client.name()).isEqualTo(SystemApiConstants.SERVICE_NAME);
            assertThat(client.path())
                    .as("%s 必须挂在内部前缀下，外部才无法直达", contract.getSimpleName())
                    .startsWith(SystemApiConstants.INTERNAL_PREFIX);
        });
    }

    @Test
    @DisplayName("contextId 唯一且都配了 fallbackFactory")
    void contextIdsShouldBeUniqueAndFallbacksPresent() {
        Set<String> contextIds = new HashSet<>();
        CONTRACTS.forEach(contract -> {
            FeignClient client = contract.getAnnotation(FeignClient.class);
            assertThat(client.contextId())
                    .as("%s 缺少 contextId，多个契约同名会启动失败", contract.getSimpleName())
                    .isNotBlank();
            assertThat(contextIds.add(client.contextId()))
                    .as("contextId 重复：%s", client.contextId())
                    .isTrue();
            assertThat(client.fallbackFactory())
                    .as("%s 未配置 fallbackFactory，下游不可用时会抛异常穿透到用户", contract.getSimpleName())
                    .isNotEqualTo(void.class);
        });
    }

    @Test
    @DisplayName("每个方法都有 HTTP 动词且返回统一响应体 R")
    void methodsShouldDeclareHttpMethodAndReturnR() {
        CONTRACTS.forEach(contract -> Arrays.stream(contract.getDeclaredMethods()).forEach(method -> {
            assertThat(httpVerbs(method))
                    .as("%s#%s 必须且只能声明一个 HTTP 动词注解", contract.getSimpleName(), method.getName())
                    .hasSize(1);
            assertThat(method.getReturnType())
                    .as("%s#%s 必须返回 R，否则兜底与全局异常处理都接不住",
                            contract.getSimpleName(), method.getName())
                    .isEqualTo(R.class);
        }));
    }

    @Test
    @DisplayName("快照 DTO 的字段顺序稳定：JSON 数组式反序列化不会错位")
    void snapshotDtoComponentsShouldStayStable() {
        assertThat(TenantInfoDTO.class.getRecordComponents())
                .extracting(component -> component.getName())
                .containsExactly("tenantId", "tenantCode", "tenantName", "tenantType", "isolationMode",
                        "schemaName", "dsKey", "status", "expireAt", "sessionVersion");
        assertThat(UserAuthSnapshotDTO.class.getRecordComponents())
                .extracting(component -> component.getName())
                .containsExactly("userId", "tenantId", "tenantCode", "username", "nickname",
                        "passwordHash", "status");
        assertThat(PermissionSnapshotDTO.class.getRecordComponents())
                .extracting(component -> component.getName())
                .containsExactly("userId", "tenantId", "tenantCode", "roles", "permissions",
                        "sessionVersion");
    }

    private static List<Annotation> httpVerbs(AnnotatedElement element) {
        List<Class<? extends Annotation>> verbs = List.of(GetMapping.class, PostMapping.class,
                PutMapping.class, DeleteMapping.class, PatchMapping.class, RequestMapping.class);
        List<Annotation> found = new ArrayList<>();
        for (Class<? extends Annotation> verb : verbs) {
            Annotation annotation = element.getAnnotation(verb);
            if (annotation != null) {
                found.add(annotation);
            }
        }
        return found;
    }
}
