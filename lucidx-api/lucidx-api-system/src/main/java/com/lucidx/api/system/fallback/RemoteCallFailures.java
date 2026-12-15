package com.lucidx.api.system.fallback;

/**
 * 兜底调用的统一措辞与脱敏。
 *
 * <p>异常信息会被写进 {@code R.msg} 原样返回给前端，因此只暴露异常类型，
 * 不拼接底层堆栈与 URL——那属于服务端日志的职责。</p>
 */
final class RemoteCallFailures {

    private RemoteCallFailures() {
    }

    static String describe(String serviceName, Throwable cause) {
        String type = cause == null ? "unknown" : cause.getClass().getSimpleName();
        return "远程服务 " + serviceName + " 不可用（" + type + "），请检查服务是否已注册到 Nacos";
    }
}
