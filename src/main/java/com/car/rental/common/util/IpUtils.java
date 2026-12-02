package com.car.rental.common.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 客户端 IP 解析工具。
 * <p>
 * 前端开发环境经 Vite 代理（以及可能的 cpolar/nginx 等外部代理）转发到后端，
 * request.getRemoteAddr() 拿到的是代理的地址（本机即 IPv6 回环 0:0:0:0:0:0:0:1），
 * 因此优先从转发头中取真实客户端 IP，并统一回环 / IPv4 映射地址的写法。
 */
public final class IpUtils {

    private static final String UNKNOWN = "unknown";

    /** 代理转发头，按优先级排列 */
    private static final String[] IP_HEADERS = {
            "X-Forwarded-For", "X-Real-IP", "Proxy-Client-IP", "WL-Proxy-Client-IP"
    };

    private IpUtils() {
    }

    /** 从当前请求上下文解析客户端 IP，无请求上下文时返回 null */
    public static String getClientIp() {
        try {
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs == null) {
                return null;
            }
            return getClientIp(attrs.getRequest());
        } catch (Exception ignored) {
            return null;
        }
    }

    /** 按代理头优先级解析客户端 IP，全部缺失时回退到 remoteAddr */
    public static String getClientIp(HttpServletRequest request) {
        for (String header : IP_HEADERS) {
            String value = request.getHeader(header);
            if (!isValid(value)) {
                continue;
            }
            // 多级代理时 X-Forwarded-For 形如 "client, proxy1, proxy2"，取第一个
            String ip = value.split(",")[0].trim();
            if (isValid(ip)) {
                return normalize(ip);
            }
        }
        return normalize(request.getRemoteAddr());
    }

    private static boolean isValid(String ip) {
        return ip != null && !ip.isEmpty() && !UNKNOWN.equalsIgnoreCase(ip);
    }

    /**
     * IPv6 回环（::1 / 0:0:0:0:0:0:0:1）统一为 127.0.0.1；
     * IPv4 映射地址（::ffff:192.168.1.10）去掉前缀，避免日志中出现冗长的 IPv6 写法。
     */
    private static String normalize(String ip) {
        if (ip == null) {
            return null;
        }
        String value = ip.trim();
        if ("::1".equals(value) || "0:0:0:0:0:0:0:1".equals(value)) {
            return "127.0.0.1";
        }
        if (value.startsWith("::ffff:")) {
            String ipv4 = value.substring("::ffff:".length());
            if (ipv4.indexOf(':') < 0) {
                return ipv4;
            }
        }
        return value;
    }
}
