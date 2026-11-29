package ma.smartcampus.auth.config;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * Paire de clés RSA pour signer les JWT (RS256).
 * Production : JWT_PRIVATE_KEY (PKCS8) et JWT_PUBLIC_KEY (X509) au format PEM, via un Secret Kubernetes.
 * Sans variables : paire éphémère générée au démarrage (développement uniquement).
 */
@Configuration
@Slf4j
public class KeyConfig {

    @Bean
    public RSAKey rsaKey(AppProperties props) throws Exception {
        String priv = props.jwt().privateKey();
        String pub = props.jwt().publicKey();
        RSAPublicKey publicKey;
        RSAPrivateKey privateKey;

        if (StringUtils.hasText(priv) && StringUtils.hasText(pub)) {
            KeyFactory kf = KeyFactory.getInstance("RSA");
            privateKey = (RSAPrivateKey) kf.generatePrivate(new PKCS8EncodedKeySpec(decodePem(priv)));
            publicKey = (RSAPublicKey) kf.generatePublic(new X509EncodedKeySpec(decodePem(pub)));
        } else {
            log.warn("JWT_PRIVATE_KEY / JWT_PUBLIC_KEY absentes : paire RSA éphémère générée (dev uniquement)");
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048);
            KeyPair kp = gen.generateKeyPair();
            publicKey = (RSAPublicKey) kp.getPublic();
            privateKey = (RSAPrivateKey) kp.getPrivate();
        }

        return new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256)
                .keyIDFromThumbprint()
                .build();
    }

    private static byte[] decodePem(String pem) {
        String clean = pem.replace("\\n", "\n")
                .replaceAll("-----[A-Z ]+-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(clean);
    }
}
