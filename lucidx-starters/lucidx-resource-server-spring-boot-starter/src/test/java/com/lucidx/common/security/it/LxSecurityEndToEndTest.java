package com.lucidx.common.security.it;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 端到端权限验证：伪造 JWT → 真实转换器 → authorities → @PreAuthorize → 租户上下文。
 *
 * <p>设计 6.4 明令禁止 mock {@code JwtAuthenticationConverter}；这里连 SecurityFilterChain 一起走真实链路，
 * 只替换了验签。</p>
 */
@SpringBootTest(
        classes = LxSecurityTestApplication.class,
        properties = "lucidx.security.permit-all=/actuator/health/**,/demo/public")
@AutoConfigureMockMvc
@DisplayName("资源服务器端到端鉴权")
class LxSecurityEndToEndTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("免认证路径匿名可访问")
    void permitAllPathShouldBeAnonymous() throws Exception {
        mockMvc.perform(get("/demo/public"))
                .andExpect(status().isOk())
                .andExpect(content().string("public"));
    }

    @Test
    @DisplayName("无 token：401 且响应体是统一 R 结构")
    void missingTokenShouldReturnJsonUnauthorized() throws Exception {
        mockMvc.perform(get("/demo/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.msg").isNotEmpty());
    }

    @Test
    @DisplayName("有 token：租户上下文由 claims 建立（普通租户）")
    void tenantContextShouldComeFromClaims() throws Exception {
        mockMvc.perform(get("/demo/me").header(AUTHORIZATION, "Bearer admin-token"))
                .andExpect(status().isOk())
                .andExpect(content().string("tenant-a:false"));
    }

    @Test
    @DisplayName("平台管理员默认进入全租户只读视图")
    void platformAdminShouldEnterPlatformWideView() throws Exception {
        mockMvc.perform(get("/demo/me").header(AUTHORIZATION, "Bearer platform-token"))
                .andExpect(status().isOk())
                .andExpect(content().string("platform:true"));
    }

    @Test
    @DisplayName("permissions 映射为 authority：有 create 权限可写入")
    void permissionShouldAllowWrite() throws Exception {
        mockMvc.perform(post("/demo/create").header(AUTHORIZATION, "Bearer admin-token"))
                .andExpect(status().isOk())
                .andExpect(content().string("created"));
    }

    @Test
    @DisplayName("缺少 create 权限：403 且响应体是统一 R 结构")
    void missingPermissionShouldReturnJsonForbidden() throws Exception {
        mockMvc.perform(post("/demo/create").header(AUTHORIZATION, "Bearer viewer-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @DisplayName("roles 映射为 ROLE_ 前缀 authority，hasRole 生效")
    void roleShouldMapToPrefixedAuthority() throws Exception {
        mockMvc.perform(get("/demo/admin").header(AUTHORIZATION, "Bearer admin-token"))
                .andExpect(status().isOk())
                .andExpect(content().string("admin"));

        mockMvc.perform(get("/demo/admin").header(AUTHORIZATION, "Bearer viewer-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("非法 token：401")
    void invalidTokenShouldBeUnauthorized() throws Exception {
        mockMvc.perform(get("/demo/me").header(AUTHORIZATION, "Bearer not-a-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }
}
