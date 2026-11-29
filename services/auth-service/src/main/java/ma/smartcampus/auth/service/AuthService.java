package ma.smartcampus.auth.service;

import jakarta.annotation.PostConstruct;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.smartcampus.auth.config.AppProperties;
import ma.smartcampus.auth.dto.ChangePasswordRequest;
import ma.smartcampus.auth.dto.LoginRequest;
import ma.smartcampus.auth.dto.ResetPasswordRequest;
import ma.smartcampus.auth.dto.TokenResponse;
import ma.smartcampus.auth.dto.UserResponse;
import ma.smartcampus.auth.entity.PasswordResetToken;
import ma.smartcampus.auth.entity.RefreshToken;
import ma.smartcampus.auth.entity.User;
import ma.smartcampus.auth.entity.UserStatus;
import ma.smartcampus.auth.event.EventPublisher;
import ma.smartcampus.auth.exception.AuthException;
import ma.smartcampus.auth.mapper.UserMapper;
import ma.smartcampus.auth.repository.PasswordResetTokenRepository;
import ma.smartcampus.auth.repository.UserRepository;
import ma.smartcampus.auth.util.ClientInfo;
import ma.smartcampus.auth.util.Tokens;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
// noRollbackFor : le compteur d'échecs et la révocation de famille doivent être persistés malgré l'exception
@Transactional(noRollbackFor = AuthException.class)
public class AuthService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final TokenService tokens;
    private final RefreshTokenService refreshTokens;
    private final PasswordResetTokenRepository resetTokens;
    private final PasswordPolicy policy;
    private final EventPublisher events;
    private final UserMapper mapper;
    private final AppProperties props;

    private String dummyHash;

    @PostConstruct
    void init() {
        // hash factice pour égaliser le temps de réponse quand l'e-mail n'existe pas
        this.dummyHash = encoder.encode("dummy-password-for-timing");
    }

    // ---------- login / refresh / logout ----------

    public TokenResponse login(LoginRequest req, ClientInfo client) {
        User user = users.findByEmailIgnoreCase(req.email().trim()).orElse(null);
        if (user == null) {
            encoder.matches(req.password(), dummyHash);
            throw invalidCredentials();
        }
        assertCanAuthenticate(user);

        // le verrou de 15 minutes est expiré : on repart de zéro
        if (user.getLockedUntil() != null && !user.getLockedUntil().isAfter(Instant.now())) {
            user.setLockedUntil(null);
            user.setFailedAttempts(0);
        }

        if (!encoder.matches(req.password(), user.getPasswordHash())) {
            registerFailure(user);
            throw invalidCredentials();
        }

        user.setFailedAttempts(0);
        user.setLockedUntil(null);
        user.setLastLoginAt(Instant.now());
        RefreshTokenService.Issued refresh = refreshTokens.issue(user.getId(), null, client.userAgent(), client.ip());
        return response(user, refresh.rawToken());
    }

    public TokenResponse refresh(String rawRefreshToken, ClientInfo client) {
        RefreshToken old = refreshTokens.validate(rawRefreshToken);
        User user = users.findById(old.getUserId())
                .orElseThrow(() -> AuthException.unauthorized("INVALID_REFRESH_TOKEN", "Refresh token invalide"));
        assertCanAuthenticate(user);
        RefreshTokenService.Issued next = refreshTokens.rotate(old, client.userAgent(), client.ip());
        return response(user, next.rawToken());
    }

    /** Avec refreshToken : révoque sa famille. Sans : révoque toutes les sessions de l'utilisateur. */
    public void logout(UUID userId, String rawRefreshToken) {
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            refreshTokens.revokeFamilyOf(rawRefreshToken, userId);
        } else {
            refreshTokens.revokeAllForUser(userId);
        }
    }

    @Transactional(readOnly = true)
    public UserResponse me(UUID userId) {
        return users.findById(userId)
                .map(mapper::toResponse)
                .orElseThrow(() -> AuthException.unauthorized("UNAUTHORIZED", "Compte introuvable"));
    }

    // ---------- mots de passe ----------

    /** Répond toujours sans révéler si le compte existe (le contrôleur renvoie 202). */
    public void forgotPassword(String email) {
        users.findByEmailIgnoreCase(email.trim())
                .filter(u -> u.getStatus() != UserStatus.DISABLED)
                .ifPresent(this::sendResetLink);
    }

    public void resetPassword(ResetPasswordRequest req) {
        PasswordResetToken token = resetTokens.findByTokenHash(Tokens.sha256(req.token()))
                .orElseThrow(AuthService::invalidResetToken);
        if (token.getUsedAt() != null || token.getExpiresAt().isBefore(Instant.now())) {
            throw invalidResetToken();
        }
        User user = users.findById(token.getUserId()).orElseThrow(AuthService::invalidResetToken);
        if (user.getStatus() == UserStatus.DISABLED) {
            throw invalidResetToken();
        }
        policy.validate(req.newPassword()); // avant de consommer le jeton
        applyNewPassword(user, req.newPassword());
        token.setUsedAt(Instant.now());
        refreshTokens.revokeAllForUser(user.getId());
    }

    public void changePassword(UUID userId, ChangePasswordRequest req) {
        User user = users.findById(userId)
                .orElseThrow(() -> AuthException.unauthorized("UNAUTHORIZED", "Compte introuvable"));
        if (!encoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw AuthException.unauthorized("INVALID_CREDENTIALS", "Mot de passe actuel incorrect");
        }
        policy.validate(req.newPassword());
        applyNewPassword(user, req.newPassword());
    }

    /** Crée un jeton de réinitialisation (30 min) et publie l'événement d'envoi du lien. */
    public void sendResetLink(User user) {
        String raw = Tokens.random();
        PasswordResetToken t = new PasswordResetToken();
        t.setUserId(user.getId());
        t.setTokenHash(Tokens.sha256(raw));
        t.setExpiresAt(Instant.now().plus(props.passwordResetTtl()));
        resetTokens.save(t);

        String link = props.frontendUrl() + "/reset-password?token=" + raw;
        events.publish(EventPublisher.PASSWORD_RESET_REQUESTED, user.getId().toString(), "PasswordResetRequested",
                Map.of("userId", user.getId().toString(),
                        "email", user.getEmail(),
                        "resetLink", link,
                        "expiresAt", t.getExpiresAt().toString()));
    }

    // ---------- interne ----------

    private void applyNewPassword(User user, String newPassword) {
        user.setPasswordHash(encoder.encode(newPassword));
        user.setFailedAttempts(0);
        user.setLockedUntil(null);
        if (user.getStatus() == UserStatus.PENDING) {
            user.setStatus(UserStatus.ACTIVE); // fin de l'état PENDING au premier changement
        }
    }

    private void assertCanAuthenticate(User user) {
        if (user.getStatus() == UserStatus.DISABLED) {
            throw AuthException.forbidden("ACCOUNT_DISABLED", "Compte désactivé");
        }
        boolean lockedByAttempts = user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now());
        if (user.getStatus() == UserStatus.LOCKED || lockedByAttempts) {
            throw AuthException.forbidden("ACCOUNT_LOCKED", "Compte verrouillé");
        }
    }

    private void registerFailure(User user) {
        user.setFailedAttempts(user.getFailedAttempts() + 1);
        if (user.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
            user.setLockedUntil(Instant.now().plus(LOCK_DURATION));
            log.warn("Compte verrouillé 15 min après {} échecs : {}", user.getFailedAttempts(), user.getId());
        }
    }

    private TokenResponse response(User user, String rawRefreshToken) {
        return new TokenResponse(tokens.issueAccessToken(user), rawRefreshToken,
                tokens.accessTtlSeconds(), mapper.toResponse(user));
    }

    private static AuthException invalidCredentials() {
        return AuthException.unauthorized("INVALID_CREDENTIALS", "Identifiants invalides");
    }

    private static AuthException invalidResetToken() {
        return AuthException.badRequest("INVALID_TOKEN", "Jeton de réinitialisation invalide ou expiré");
    }
}
