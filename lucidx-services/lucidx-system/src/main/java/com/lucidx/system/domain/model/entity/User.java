package com.lucidx.system.domain.model.entity;

import java.util.Objects;
import java.util.regex.Pattern;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;

/**
 * 用户聚合根。
 *
 * <p>不含 {@code tenantId}：租户归属由持久化层的租户拦截器写入与过滤，
 * 领域对象一旦带上租户字段，就会出现"从库里读出来再写回去"把租户改成别家的风险。</p>
 *
 * <p>密码只以哈希形式存在于聚合中：明文口令从 Controller 进来后，在应用层立刻加密，
 * 领域层看不到也不需要看到明文。</p>
 */
public class User {

	/**
	 * 登录名规则：字母数字开头，允许 {@code . _ @ -}，长度 3~64
	 */
	private static final Pattern USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_.@-]{2,63}$");

	private final Long id;
	private final String username;
	private final String passwordHash;
	private final String nickname;
	private final String email;
	private final String mobile;
	private final String status;
	private final long sessionVersion;

	private User(Long id, String username, String passwordHash, String nickname, String email,
				String mobile, String status, long sessionVersion) {
		this.id = id;
		this.username = username;
		this.passwordHash = passwordHash;
		this.nickname = nickname;
		this.email = email;
		this.mobile = mobile;
		this.status = status;
		this.sessionVersion = sessionVersion;
	}

	public static User create(Long id, String username, String passwordHash, String nickname,
			String email, String mobile) {
		validateUsername(username);
		validatePasswordHash(passwordHash);
		return new User(id, username, passwordHash, nickname, email, mobile, LxConstants.STATUS_ACTIVE, 0L);
	}

	/**
	 * 从持久化层重建：不做业务校验，避免历史数据一读就抛异常
	 */
	public static User restore(Long id, String username, String passwordHash, String nickname,
			String email, String mobile, String status) {
		return restore(id, username, passwordHash, nickname, email, mobile, status, 0L);
	}

	public static User restore(Long id, String username, String passwordHash, String nickname,
			String email, String mobile, String status, long sessionVersion) {
		return new User(id, username, passwordHash, nickname, email, mobile, status, sessionVersion);
	}

	private static void validateUsername(String username) {
		if (username == null || !USERNAME_PATTERN.matcher(username).matches()) {
			throw new ServiceException(ErrorCode.PARAM_INVALID,
				"用户名必须是 3~64 位字母、数字或 . _ @ -，且以字母或数字开头");
		}
	}

	private static void validatePasswordHash(String passwordHash) {
		if (passwordHash == null || passwordHash.isBlank()) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "密码哈希不能为空");
		}
	}

	public User updateProfile(String newNickname, String newEmail, String newMobile) {
		return new User(this.id, this.username, this.passwordHash, newNickname, newEmail, newMobile,
				this.status, this.sessionVersion);
	}

	public User changePassword(String newPasswordHash) {
		validatePasswordHash(newPasswordHash);
		return new User(this.id, this.username, newPasswordHash, this.nickname, this.email, this.mobile,
				this.status, this.sessionVersion);
	}

	public User changeStatus(String targetStatus) {
		String target = targetStatus == null ? "" : targetStatus.trim().toUpperCase();
		if (!LxConstants.STATUS_ACTIVE.equals(target) && !LxConstants.STATUS_DISABLED.equals(target)) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "状态只能是 ACTIVE 或 DISABLED");
		}
		return new User(this.id, this.username, this.passwordHash, this.nickname, this.email, this.mobile,
				target, this.sessionVersion);
	}

	public boolean active() {
		return LxConstants.STATUS_ACTIVE.equals(this.status);
	}

	public Long getId() {
		return this.id;
	}

	public String getUsername() {
		return this.username;
	}

	public String getPasswordHash() {
		return this.passwordHash;
	}

	public String getNickname() {
		return this.nickname;
	}

	public String getEmail() {
		return this.email;
	}

	public String getMobile() {
		return this.mobile;
	}

	public String getStatus() {
		return this.status;
	}

	public long sessionVersion() {
		return this.sessionVersion;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof User user && Objects.equals(this.id, user.id);
	}

	@Override
	public int hashCode() {
		return Objects.hashCode(this.id);
	}
}
