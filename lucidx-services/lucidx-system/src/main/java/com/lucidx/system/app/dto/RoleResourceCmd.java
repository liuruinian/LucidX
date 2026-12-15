package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 角色授权入参：传的是「用户勾选的节点」而不是展开后的全集。
 *
 * <p>展开由服务端做：前端不知道、也不该知道树里每个菜单下面挂了哪些按钮与接口，
 * 让前端算闭包等于把授权正确性交给了页面。</p>
 */
@Data
public class RoleResourceCmd {

    @NotNull(message = "资源列表不能为 null；清空授权请传空数组")
    private List<Long> resourceIds;
}
