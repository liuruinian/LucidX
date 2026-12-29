package com.lucidx.ai.infrastructure.security;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/** Reject unsafe destinations before an AI service makes an outbound request. */
public final class OutboundUrlPolicy {
	private OutboundUrlPolicy() { }

	public static URI requireHttpsPublic(URI uri) {
		return requireHttpsPublic(uri, false);
	}

	public static URI requireHttpsPublic(URI uri, boolean allowLoopbackTest) {
		if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
				|| uri.getUserInfo() != null || uri.getPort() == 80) {
			if (!allowLoopbackTest || uri == null || uri.getHost() == null || uri.getUserInfo() != null
					|| !"http".equalsIgnoreCase(uri.getScheme()) || !isLoopback(uri.getHost())) {
				throw new IllegalArgumentException("出站地址必须是无凭据的 HTTPS 地址");
			}
			return uri;
		}
		return validateResolvedAddress(uri);
	}

	private static URI validateResolvedAddress(URI uri) {
		if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
			throw new IllegalArgumentException("出站地址必须是无凭据的 HTTPS 地址");
		}
		try {
			for (InetAddress address : InetAddress.getAllByName(uri.getHost())) {
				if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
						|| address.isSiteLocalAddress() || address.isMulticastAddress()) {
					throw new IllegalArgumentException("出站地址指向受保护网络");
				}
			}
		}
		catch (UnknownHostException failure) {
			throw new IllegalArgumentException("出站地址无法解析", failure);
		}
		return uri;
	}

	private static boolean isLoopback(String host) {
		try {
			return InetAddress.getByName(host).isLoopbackAddress();
		}
		catch (UnknownHostException failure) {
			return false;
		}
	}
}
