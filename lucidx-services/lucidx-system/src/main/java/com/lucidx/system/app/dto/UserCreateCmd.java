package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonAnySetter;

/**
 * 新建用户入参。
 *
 * <p>密码是明文进来的，只在应用层停留一次（立刻 BCrypt）；领域对象与库里都只有哈希。</p>
 */
@Data
public class UserCreateCmd {

    @NotBlank(message = "用户名不能为空")
    @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9_.@-]{2,63}$",
        message = "用户名必须是 3~64 位字母、数字或 . _ @ -，且以字母或数字开头")
    private String username;

    /**
     * 明文口令；服务端不保存、不回显
     */
    @NotBlank(message = "密码不能为空")
    @Size(min = 8, max = 64, message = "密码长度 8~64")
    @ToString.Exclude
    private String password;

    @Size(max = 64, message = "昵称不超过 64 字符")
    private String nickname;

    @Email(message = "邮箱格式不正确")
    @Size(max = 128, message = "邮箱不超过 128 字符")
    @ToString.Exclude
    private String email;

    @JsonIgnore
    private boolean emailProvided;
    @Size(max = 32, message = "手机号不超过 32 字符")
    @ToString.Exclude
    private String mobile;
    @JsonIgnore
    private boolean mobileProvided;

    public void setEmail(String email) {
        this.email = email;
        this.emailProvided = true;
    }

    public void setMobile(String mobile) {
        this.mobile = mobile;
        this.mobileProvided = true;
    }

    @JsonAnySetter
    public void rejectUnknown(String key, Object value) {
        throw new IllegalArgumentException("不支持的用户请求字段");
    }
}
