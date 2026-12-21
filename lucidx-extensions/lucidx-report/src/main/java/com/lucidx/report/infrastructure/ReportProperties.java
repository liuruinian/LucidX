package com.lucidx.report.infrastructure;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import jakarta.validation.constraints.AssertTrue;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** 指定服务端 PDF 字体文件，留空时使用内置字体。 */
@Validated
@ConfigurationProperties("lucidx.extensions.report")
public record ReportProperties(@DefaultValue("") String font) {

	@AssertTrue(message = "报表字体路径不能包含上级目录或非法字符")
	public boolean isFontPathValid() {
		try {
			for (Path component : Path.of(this.font)) {
				if ("..".equals(component.toString())) {
					return false;
				}
			}
			return true;
		}
		catch (InvalidPathException invalid) {
			return false;
		}
	}

	@Override
	public String toString() {
		return "ReportProperties[redacted]";
	}
}
