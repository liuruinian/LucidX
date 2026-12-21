package com.lucidx.codegen;

record Artifact(
	Ownership owner,
	String path,
	String content
) {
	String signature() {
		return this.content.lines()
			.filter(line -> line.contains("lucidx-codegen:v1 "))
			.findFirst()
			.orElseThrow(() -> new IllegalStateException("缺少生成标记 · " + this.path));
	}
}
