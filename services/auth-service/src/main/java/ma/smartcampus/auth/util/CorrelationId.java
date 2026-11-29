package ma.smartcampus.auth.util;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

public final class CorrelationId {
    public static final String HEADER = "X-Correlation-Id";

    private CorrelationId() {}

    public static String of(HttpServletRequest req) {
        String h = req.getHeader(HEADER);
        return StringUtils.hasText(h) ? h : current();
    }

    public static String current() {
        String mdc = MDC.get("correlationId");
        if (StringUtils.hasText(mdc)) {
            return mdc;
        }
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            String h = attrs.getRequest().getHeader(HEADER);
            if (StringUtils.hasText(h)) {
                return h;
            }
        }
        return UUID.randomUUID().toString();
    }
}
