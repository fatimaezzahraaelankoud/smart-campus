package ma.smartcampus.auth.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.util.StringUtils;

public record ClientInfo(String userAgent, String ip) {
    public static ClientInfo from(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        String ip = StringUtils.hasText(xff) ? xff.split(",")[0].trim() : req.getRemoteAddr();
        if (ip != null && ip.length() > 45) {
            ip = ip.substring(0, 45);
        }
        return new ClientInfo(req.getHeader("User-Agent"), ip);
    }
}
