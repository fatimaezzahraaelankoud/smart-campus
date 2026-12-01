package ma.smartcampus.auth.controller;

import java.util.Map;
import lombok.RequiredArgsConstructor;
import ma.smartcampus.auth.service.TokenService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class JwksController {

    private final TokenService tokens;

    /** Consommé par la gateway (JWK_SET_URI) et les autres services pour valider les JWT. */
    @GetMapping(value = "/api/v1/auth/.well-known/jwks.json", produces = "application/json")
    public Map<String, Object> jwks() {
        return tokens.jwks();
    }
}
