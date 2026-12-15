package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 用户聚合的纯内存规则。
 */
@DisplayName("用户聚合")
class UserTest {

    private static final String HASH = "$2a$10$abcdefghijklmnopqrstuv";

    @Test
    @DisplayName("新建：默认 ACTIVE，密码只以哈希存在")
    void createShouldStartActiveWithHash() {
        User user = User.create(1L, "alice", HASH, "爱丽丝", "alice@example.com", "13800000000");

        assertThat(user.active()).isTrue();
        assertThat(user.getPasswordHash()).isEqualTo(HASH);
        assertThat(user.getUsername()).isEqualTo("alice");
    }

    @Test
    @DisplayName("用户名规则：禁止汉字、空格、过短，允许 . _ @ -")
    void usernameShouldFollowPattern() {
        assertThatThrownBy(() -> User.create(1L, "爱丽丝", HASH, null, null, null))
                .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> User.create(1L, "a b", HASH, null, null, null))
                .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> User.create(1L, "ab", HASH, null, null, null))
                .as("至少 3 位")
                .isInstanceOf(ServiceException.class);

        assertThat(User.create(1L, "alice.w", HASH, null, null, null).getUsername()).isEqualTo("alice.w");
        assertThat(User.create(1L, "alice@corp", HASH, null, null, null).getUsername()).isEqualTo("alice@corp");
    }

    @Test
    @DisplayName("改密码：空哈希直接拒绝")
    void changePasswordShouldRejectBlankHash() {
        User user = User.create(1L, "alice", HASH, null, null, null);

        assertThatThrownBy(() -> user.changePassword(" "))
                .isInstanceOf(ServiceException.class);
        assertThat(user.changePassword("$2a$10$newhash").getPasswordHash()).isEqualTo("$2a$10$newhash");
    }

    @Test
    @DisplayName("状态流转：只接受 ACTIVE / DISABLED")
    void changeStatusShouldValidate() {
        User user = User.create(1L, "alice", HASH, null, null, null);

        assertThat(user.changeStatus("disabled").getStatus()).isEqualTo(LxConstants.STATUS_DISABLED);
        assertThatThrownBy(() -> user.changeStatus("LOCKED")).isInstanceOf(ServiceException.class);
    }

    @Test
    @DisplayName("资料变更不影响状态与密码")
    void updateProfileShouldKeepStatusAndHash() {
        User user = User.create(1L, "alice", HASH, "爱丽丝", null, null).changeStatus("DISABLED");

        User updated = user.updateProfile("Alicia", "a@b.com", "1");

        assertThat(updated.getNickname()).isEqualTo("Alicia");
        assertThat(updated.getStatus()).isEqualTo(LxConstants.STATUS_DISABLED);
        assertThat(updated.getPasswordHash()).isEqualTo(HASH);
    }

    @Test
    @DisplayName("restore 不做业务校验")
    void restoreShouldSkipValidation() {
        User user = User.restore(1L, "中文用户名", HASH, null, null, null, "UNKNOWN");

        assertThat(user.getUsername()).isEqualTo("中文用户名");
        assertThat(user.active()).isFalse();
    }
}
