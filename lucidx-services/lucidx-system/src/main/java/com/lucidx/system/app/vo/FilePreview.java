package com.lucidx.system.app.vo;

/** 已完成授权、大小、摘要与内容复验的文件预览。 */
public record FilePreview(FileVO metadata, byte[] content) {
	@Override
	public String toString() {
		return "FilePreview[id=" + this.metadata.id() + "]";
	}
}
