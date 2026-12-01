package ma.smartcampus.auth.service;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import ma.smartcampus.auth.config.AppProperties;
import ma.smartcampus.auth.entity.User;
import org.springframework.stereotype.Service;

/**
 * Émission des access tokens JWT RS256 et publication du JWKS.
 * Adaptateur local : peut être remplacé par JwtService de `common` une fois sa signature confirmée.
 */
@Service
public class TokenService {

    private final RSAKey rsaKey;
    private final AppProperties props;
    private final JWSSigner signer;

    public TokenService(RSAKey rsaKey, AppProperties props) throws JOSEException {
        this.rsaKey = rsaKey;
        this.props = props;
        this.signer = new RSASSASigner(rsaKey);
    }

    /** Claims : sub (userId), email, role, iat, exp, jti (+ iss, attendu par la gateway). */
    public String issueAccessToken(User user) {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(props.jwt().issuer())
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .claim("role", user.getRole().name())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(props.jwt().accessTtl())))
                .jwtID(UUID.randomUUID().toString())
                .build();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(rsaKey.getKeyID()).type(JOSEObjectType.JWT).build(),
                claims);
        try {
            jwt.sign(signer);
        } catch (JOSEException e) {
            throw new IllegalStateException("Signature du JWT impossible", e);
        }
        return jwt.serialize();
    }

    public long accessTtlSeconds() {
        return props.jwt().accessTtl().toSeconds();
    }

    /** JWKS public : ne contient que la clé publique. */
    public Map<String, Object> jwks() {
        return new JWKSet(rsaKey.toPublicJWK()).toJSONObject();
    }
}
