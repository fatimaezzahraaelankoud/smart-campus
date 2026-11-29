package ma.smartcampus.auth.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.smartcampus.auth.entity.Role;
import ma.smartcampus.auth.entity.User;
import ma.smartcampus.auth.entity.UserStatus;
import ma.smartcampus.auth.repository.UserRepository;
import ma.smartcampus.auth.service.PasswordPolicy;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** Jeu de données de démarrage : compte ADMIN dont le mot de passe vient de l'environnement. */
@Component
@RequiredArgsConstructor
@Slf4j
public class AdminBootstrap implements ApplicationRunner {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final AppProperties props;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String email = props.admin().email().toLowerCase();
        String password = props.admin().initialPassword();
        if (users.existsByEmailIgnoreCase(email)) {
            return;
        }
        if (!StringUtils.hasText(password)) {
            log.warn("ADMIN_INITIAL_PASSWORD absent : le compte {} n'est pas créé", email);
            return;
        }
        policy.validate(password);
        User admin = new User();
        admin.setEmail(email);
        admin.setPasswordHash(encoder.encode(password));
        admin.setRole(Role.ADMIN);
        admin.setStatus(UserStatus.ACTIVE);
        users.save(admin);
        log.info("Compte administrateur initial créé : {}", email);
    }
}
