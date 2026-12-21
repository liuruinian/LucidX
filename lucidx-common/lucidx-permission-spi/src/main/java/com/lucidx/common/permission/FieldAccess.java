package com.lucidx.common.permission;

import java.util.Objects;

/**
 * 字段读写是独立能力；隐藏优先作为无授权缺省，多个当前操作角色取能力并集。
 */
public record FieldAccess(Read read, boolean writable) {
	public FieldAccess {
		Objects.requireNonNull(read, "字段读取策略不能为空");
	}

	public static FieldAccess hidden() {
		return new FieldAccess(Read.HIDDEN, false);
	}

	public FieldAccess union(FieldAccess other) {
		return new FieldAccess(this.read.ordinal() >= other.read.ordinal() ? this.read : other.read,
				this.writable || other.writable);
	}

	public boolean privileged() {
		return this.read != Read.HIDDEN || this.writable;
	}

	public enum Read {HIDDEN, MASKED, RAW}
}
