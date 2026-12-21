package com.lucidx.common.web.filter;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import org.jspecify.annotations.Nullable;

/**
 * 请求参数转义包装器：只改参数，不碰请求体与路径。
 */
public class XssRequestWrapper extends HttpServletRequestWrapper {

	public XssRequestWrapper(HttpServletRequest request) {
		super(request);
	}

	@Override
	public @Nullable String getParameter(String name) {
		return XssEscapes.escape(super.getParameter(name));
	}

	@Override
	public String @Nullable [] getParameterValues(String name) {
		// Servlet 约定缺失参数返回 null，存在的数组始终按值复制。
		return Optional.ofNullable(super.getParameterValues(name))
			.map(XssEscapes::escape)
			.orElse(null);
	}

	@Override
	public Map<String, String[]> getParameterMap() {
		Map<String, String[]> source = super.getParameterMap();
		Map<String, String[]> escaped = new LinkedHashMap<>(source.size());
		source.forEach((key, values) -> escaped.put(key, XssEscapes.escape(values)));
		return Map.copyOf(escaped);
	}
}
