package ma.smartcampus.auth.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import ma.smartcampus.auth.util.CorrelationId;

/** Format d'erreur unique du cahier (section 3.3). */
public record ApiError(Instant timestamp, int status, String code, String message, String path, String correlationId) {
    public static ApiError of(int status, String code, String message, HttpServletRequest req) {
        return new ApiError(Instant.now(), status, code, message, req.getRequestURI(), CorrelationId.of(req));
    }
}
