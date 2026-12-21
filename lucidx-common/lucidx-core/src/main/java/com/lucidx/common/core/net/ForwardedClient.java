package com.lucidx.common.core.net;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.function.Function;

/**
 * 在首次读取转发头前验证直接连接方，从最近一跳向外查找。调用方须提供不查询 DNS 的字面地址解析器。
 */
public final class ForwardedClient {
    private ForwardedClient() {
    }

    public static String address(InetSocketAddress remote, List<String> forwarded, List<String> trusted,
                                 Function<String, InetAddress> literal, String unknown) {
        if (remote == null || remote.getAddress() == null) {
            return unknown;
        }
        String peer = remote.getAddress().getHostAddress();
        if (trusted == null || !trusted.contains(peer) || forwarded == null || forwarded.size() != 1
            || forwarded.getFirst().length() > 1024) {
            return peer;
        }
        var chain = forwarded.getFirst().split(",", -1);
        if (chain.length > 16) {
            return peer;
        }
        for (int i = chain.length - 1; i >= 0; i--) {
            var next = literal.apply(chain[i].trim());
            if (next == null) {
                return peer;
            }
            if (!trusted.contains(next.getHostAddress())) {
                return next.getHostAddress();
            }
        }
        return peer;
    }
}
