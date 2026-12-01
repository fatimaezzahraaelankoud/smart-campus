package ma.smartcampus.auth.service;

import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.smartcampus.auth.dto.CreateUserRequest;
import ma.smartcampus.auth.dto.PageResponse;
import ma.smartcampus.auth.dto.UserResponse;
import ma.smartcampus.auth.entity.Role;
import ma.smartcampus.auth.entity.User;
import ma.smartcampus.auth.entity.UserStatus;
import ma.smartcampus.auth.event.EventPublisher;
import ma.smartcampus.auth.exception.AuthException;
import ma.smartcampus.auth.mapper.UserMapper;
import ma.smartcampus.auth.repository.UserRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** Gestion des comptes par l'administrateur. */
@Service
@RequiredArgsConstructor
@Transactional
public class UserService {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final EventPublisher events;
    private final UserMapper mapper;
    private final RefreshTokenService refreshTokens;
    private final AuthService authService;

    public UserResponse create(CreateUserRequest req) {
        String email = req.email().trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(email)) {
            throw AuthException.conflict("EMAIL_ALREADY_USED", "Cet e-mail est déjà utilisé");
        }
        boolean hasTemporary = StringUtils.hasText(req.temporaryPassword());
        String password;
        if (hasTemporary) {
            policy.validate(req.temporaryPassword());
            password = req.temporaryPassword();
        } else {
            password = policy.generate(); // inconnu de tous : l'utilisateur définit le sien via le lien
        }

        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(encoder.encode(password));
        user.setRole(req.role());
        user.setStatus(UserStatus.PENDING);
        users.save(user);

        events.publish(EventPublisher.USER_CREATED, user.getId().toString(), "UserCreated",
                Map.of("userId", user.getId().toString(), "email", user.getEmail(), "role", user.getRole().name()));
        if (!hasTemporary) {
            authService.sendResetLink(user);
        }
        return mapper.toResponse(user);
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(Role role, UserStatus status, String q, Pageable pageable) {
        Specification<User> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (role != null) predicates.add(cb.equal(root.get("role"), role));
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            if (StringUtils.hasText(q)) {
                predicates.add(cb.like(cb.lower(root.get("email")), "%" + q.trim().toLowerCase() + "%"));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return PageResponse.from(users.findAll(spec, pageable).map(mapper::toResponse));
    }

    @Transactional(readOnly = true)
    public UserResponse get(UUID id) {
        return mapper.toResponse(find(id));
    }

    public UserResponse changeRole(UUID adminId, UUID id, Role newRole) {
        User user = find(id);
        if (id.equals(adminId)) {
            throw AuthException.conflict("CANNOT_MODIFY_SELF", "Un administrateur ne peut pas se rétrograder lui-même");
        }
        if (user.getRole() == Role.ADMIN && newRole != Role.ADMIN && users.countByRole(Role.ADMIN) <= 1) {
            throw AuthException.conflict("LAST_ADMIN", "Impossible de retirer le dernier administrateur");
        }
        Role old = user.getRole();
        if (old != newRole) {
            user.setRole(newRole);
            events.publish(EventPublisher.USER_ROLE_CHANGED, id.toString(), "UserRoleChanged",
                    Map.of("userId", id.toString(), "oldRole", old.name(), "newRole", newRole.name()));
        }
        return mapper.toResponse(user);
    }

    public UserResponse changeStatus(UUID adminId, UUID id, UserStatus status) {
        if (status == UserStatus.PENDING) {
            throw AuthException.badRequest("INVALID_STATUS", "PENDING ne peut pas être imposé manuellement");
        }
        User user = find(id);
        if (id.equals(adminId) && status != UserStatus.ACTIVE) {
            throw AuthException.conflict("CANNOT_MODIFY_SELF", "Un administrateur ne peut pas se désactiver lui-même");
        }
        user.setStatus(status);
        if (status == UserStatus.ACTIVE) {
            user.setFailedAttempts(0);
            user.setLockedUntil(null);
        } else {
            refreshTokens.revokeAllForUser(id);
        }
        if (status == UserStatus.DISABLED) {
            events.publish(EventPublisher.USER_DEACTIVATED, id.toString(), "UserDeactivated",
                    Map.of("userId", id.toString()));
        }
        return mapper.toResponse(user);
    }

    /**
     * Réinitialisation par l'ADM : l'ancien mot de passe est invalidé, le compte repasse en PENDING
     * et l'utilisateur reçoit un lien pour définir le sien (aucun mot de passe ne circule dans Kafka).
     */
    public void adminResetPassword(UUID id) {
        User user = find(id);
        if (user.getStatus() == UserStatus.DISABLED) {
            throw AuthException.conflict("ACCOUNT_DISABLED", "Compte désactivé");
        }
        user.setPasswordHash(encoder.encode(policy.generate()));
        user.setStatus(UserStatus.PENDING);
        user.setFailedAttempts(0);
        user.setLockedUntil(null);
        refreshTokens.revokeAllForUser(id);
        authService.sendResetLink(user);
    }

    private User find(UUID id) {
        return users.findById(id)
                .orElseThrow(() -> AuthException.notFound("USER_NOT_FOUND", "Compte introuvable"));
    }
}
