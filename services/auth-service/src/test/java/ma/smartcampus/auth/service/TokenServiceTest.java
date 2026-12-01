package ma.smartcampus.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ma.smartcampus.auth.config.AppProperties;
import ma.smartcampus.auth.config.KeyConfig;
import ma.smartcampus.auth.entity.Role;
import ma.smartcampus.auth.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TokenServiceTest {

    private RSAKey rsaKey;
    private TokenService service;
    private User user;

    @BeforeEach
    void setUp() throws Exception {
        AppProperties props = new AppProperties(
                new AppProperties.Jwt("smart-campus", Duration.ofMinutes(15), Duration.ofDays(7), null, null),
                Duration.ofMinutes(30), "http://localhost:3000",
                new AppProperties.Admin("admin@campus.local", null));
        rsaKey = new KeyConfig().rsaKey(props);
        service = new TokenService(rsaKey, props);
        user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail("etu@campus.local");
        user.setRole(Role.ETUDIANT);
    }

    @Test
    void issuedTokenIsSignedAndContainsExpectedClaims() throws Exception {
        SignedJWT jwt = SignedJWT.parse(service.issueAccessToken(user));

        assertTrue(jwt.verify(new RSASSAVerifier(rsaKey.toRSAPublicKey())));
        JWTClaimsSet c = jwt.getJWTClaimsSet();
        assertEquals(user.getId().toString(), c.getSubject());
        assertEquals("etu@campus.local", c.getStringClaim("email"));
        assertEquals("ETUDIANT", c.getStringClaim("role"));
        assertEquals("smart-campus", c.getIssuer());
        assertNotNull(c.getJWTID());
        assertEquals(900, (c.getExpirationTime().getTime() - c.getIssueTime().getTime()) / 1000);
    }

    @Test
    @SuppressWarnings("unchecked")
    void jwksExposesOnlyThePublicKey() {
        List<Map<String, Object>> keys = (List<Map<String, Object>>) service.jwks().get("keys");
        assertEquals(1, keys.size());
        assertEquals(rsaKey.getKeyID(), keys.get(0).get("kid"));
        assertFalse(keys.get(0).containsKey("d"), "la clé privée ne doit jamais apparaître dans le JWKS");
    }
}
