package com.lucidx.system.domain.model.value;

/**
 * APISIX 上游节点。
 */
public record UpstreamNode(String host, int port, int weight) {

    public String nodeKey() {
        return host + ":" + port;
    }
}
