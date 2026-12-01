package ma.smartcampus.auth.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @DefaultValue Jwt jwt,
        @DefaultValue("PT30M") Duration passwordResetTtl,
        @DefaultValue("http://localhost:3000") String frontendUrl,
        @DefaultValue Admin admin) {

    public record Jwt(
            @DefaultValue("smart-campus") String issuer,
            @DefaultValue("PT15M") Duration accessTtl,
            @DefaultValue("P7D") Duration refreshTtl,
            String privateKey,
            String publicKey) {}

    public record Admin(
            @DefaultValue("admin@campus.local") String email,
            String initialPassword) {}
}
