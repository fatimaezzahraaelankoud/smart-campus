package ma.smartcampus.auth.service;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.smartcampus.auth.config.AppProperties;
import ma.smartcampus.auth.entity.RefreshToken;
import ma.smartcampus.auth.exception.AuthException;
import ma.smartcampus.auth.repository.RefreshTokenRepository;
import ma.smartcampus.auth.util.Tokens;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Refresh tokens opaques : stockés hachés (SHA-256), rotation à chaque usage, détection de rejeu. */
@Service
@RequiredArgsConstructor
@Transactional(noRollbackFor = AuthException.class)
public class RefreshTokenService {

    public record Issued(String rawToken, RefreshToken entity) {}

    private final RefreshTokenRepository repo;
    private final AppProperties props;

    public Issued issue(UUID userId, UUID familyId, String userAgent, String ip) {
        String raw = Tokens.random();
        RefreshToken t = new RefreshToken();
        t.setUserId(userId);
        t.setFamilyId(familyId != null ? familyId : UUID.randomUUID());
        t.setTokenHash(Tokens.sha256(raw));
        t.setExpiresAt(Instant.now().plus(props.jwt().refreshTtl()));
        t.setUserAgent(truncate(userAgent));
        t.setIp(ip);
        return new Issued(raw, repo.save(t));
    }

    /** Vérifie un jeton présenté. Un jeton déjà consommé révoque toute sa famille. */
    public RefreshToken validate(String raw) {
        RefreshToken t = repo.findByTokenHash(Tokens.sha256(raw))
                .orElseThrow(() -> AuthException.unauthorized("INVALID_REFRESH_TOKEN", "Refresh token invalide"));
        if (t.getRevokedAt() != null) {
            repo.revokeFamily(t.getFamilyId(), Instant.now());
            throw AuthException.unauthorized("REFRESH_TOKEN_REUSED", "Refresh token déjà utilisé : session révoquée");
        }
        if (t.getExpiresAt().isBefore(Instant.now())) {
            throw AuthException.unauthorized("REFRESH_TOKEN_EXPIRED", "Refresh token expiré");
        }
        return t;
    }

    /** Consomme l'ancien jeton et en émet un nouveau dans la même famille. */
    public Issued rotate(RefreshToken old, String userAgent, String ip) {
        Issued next = issue(old.getUserId(), old.getFamilyId(), userAgent, ip);
        old.setRevokedAt(Instant.now());
        old.setReplacedBy(next.entity().getId());
        return next;
    }

    public void revokeFamilyOf(String raw, UUID userId) {
        repo.findByTokenHash(Tokens.sha256(raw))
                .filter(t -> t.getUserId().equals(userId))
                .ifPresent(t -> repo.revokeFamily(t.getFamilyId(), Instant.now()));
    }

    public void revokeAllForUser(UUID userId) {
        repo.revokeAllForUser(userId, Instant.now());
    }

    private static String truncate(String s) {
        return s != null && s.length() > 255 ? s.substring(0, 255) : s;
    }
}
