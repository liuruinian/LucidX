package com.lucidx.common.web.filter;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 请求参数转义包装器：只改参数，不碰请求体与路径。
 */
public class XssRequestWrapper extends HttpServletRequestWrapper {

    public XssRequestWrapper(HttpServletRequest request) {
        super(request);
    }

    @Override
    public String getParameter(String name) {
        return XssEscapes.escape(super.getParameter(name));
    }

    @Override
    public String[] getParameterValues(String name) {
        return XssEscapes.escape(super.getParameterValues(name));
    }

    @Override
    public Map<String, String[]> getParameterMap() {
        Map<String, String[]> source = super.getParameterMap();
        Map<String, String[]> escaped = new LinkedHashMap<>(source.size());
        source.forEach((key, values) -> escaped.put(key, XssEscapes.escape(values)));
        return Map.copyOf(escaped);
    }
}
