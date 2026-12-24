package com.lucidx.system.app.service.support;

import java.util.Locale;
import java.util.regex.Pattern;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.model.entity.Resource;

/** 资源页面目标的跨层校验规则。 */
public final class ResourceRules {

	private static final Pattern COMPONENT = Pattern.compile("[a-z0-9][a-z0-9/_-]*");

	private ResourceRules() {
	}

	public static void validatePageTarget(Resource resource) {
		if (resource.isMenu()) {
			boolean pageTarget = resource.isVisible() || hasText(resource.getRoutePath())
					|| hasText(resource.getComponent());
			if (pageTarget && (!hasText(resource.getRoutePath()) || !hasText(resource.getComponent()))) {
				throw invalid("可见菜单必须同时配置路由和组件");
			}
		}
		if (hasText(resource.getRoutePath())) {
			validateRoute(resource.getRoutePath());
		}
		if (resource.isMenu() && hasText(resource.getComponent())) {
			validateComponent(resource.getComponent());
		}
	}

	public static String normalizeRoute(String routePath) {
		if (routePath == null) {
			return "";
		}
		String normalized = routePath.trim().toLowerCase(Locale.ROOT).replaceAll("/+$", "");
		return normalized.isEmpty() ? "/" : normalized;
	}

	private static void validateRoute(String routePath) {
		if (!routePath.startsWith("/") || routePath.startsWith("//") || routePath.length() > 256
				|| routePath.matches(".*[\\s\\\\?#].*")) {
			throw invalid("路由必须是以单个 / 开头的站内路径，且不能包含空白、查询串或锚点");
		}
	}

	private static void validateComponent(String component) {
		if (component.length() > 256 || !COMPONENT.matcher(component).matches()
				|| component.contains("..") || component.startsWith("/") || component.endsWith("/")) {
			throw invalid("组件路径必须为 views 下的相对路径，且不能包含上级目录");
		}
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}

	private static ServiceException invalid(String message) {
		return new ServiceException(ErrorCode.PARAM_INVALID, message);
	}
}
