package com.lucidx.common.web.filter;

/**
 * XSS 转义工具：只做 HTML 元字符转义，不做"删标签"这种会改变数据语义的处理。
 */
final class XssEscapes {

    private XssEscapes() {
    }

    /**
     * 转义 {@code & < > " '}；{@code &} 必须最先处理，否则会把后续替换出来的实体再次转义。
     */
    static String escape(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        StringBuilder builder = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '&' -> builder.append("&amp;");
                case '<' -> builder.append("&lt;");
                case '>' -> builder.append("&gt;");
                case '"' -> builder.append("&quot;");
                case '\'' -> builder.append("&#x27;");
                default -> builder.append(ch);
            }
        }
        return builder.toString();
    }

    static String[] escape(String[] values) {
        if (values == null) {
            return null;
        }
        String[] escaped = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            escaped[i] = escape(values[i]);
        }
        return escaped;
    }
}
