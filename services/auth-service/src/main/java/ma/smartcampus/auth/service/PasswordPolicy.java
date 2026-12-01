package ma.smartcampus.auth.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import ma.smartcampus.auth.exception.AuthException;
import org.springframework.stereotype.Component;

/** Règles du cahier : 10 caractères min, maj, min, chiffre, spécial, hors liste des mots de passe courants. */
@Component
public class PasswordPolicy {

    private static final SecureRandom RNG = new SecureRandom();
    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SPECIAL = "!@#$%&*?";

    private final Set<String> common;

    public PasswordPolicy() {
        this.common = loadCommon();
    }

    public void validate(String password) {
        List<String> problems = new ArrayList<>();
        if (password == null || password.length() < 10) {
            problems.add("10 caractères minimum");
        } else if (password.length() > 72) {
            problems.add("72 caractères maximum");
        }
        if (password != null) {
            if (!password.matches(".*[A-Z].*")) problems.add("une majuscule");
            if (!password.matches(".*[a-z].*")) problems.add("une minuscule");
            if (!password.matches(".*\\d.*")) problems.add("un chiffre");
            if (!password.matches(".*[^A-Za-z0-9].*")) problems.add("un caractère spécial");
            if (common.contains(password.toLowerCase())) problems.add("mot de passe trop courant");
        }
        if (!problems.isEmpty()) {
            throw AuthException.badRequest("WEAK_PASSWORD",
                    "Mot de passe trop faible : " + String.join(", ", problems));
        }
    }

    /** Mot de passe aléatoire conforme à la politique (16 caractères). */
    public String generate() {
        String all = UPPER + LOWER + DIGITS + SPECIAL;
        List<Character> chars = new ArrayList<>();
        chars.add(pick(UPPER));
        chars.add(pick(LOWER));
        chars.add(pick(DIGITS));
        chars.add(pick(SPECIAL));
        while (chars.size() < 16) {
            chars.add(pick(all));
        }
        Collections.shuffle(chars, RNG);
        StringBuilder sb = new StringBuilder();
        chars.forEach(sb::append);
        return sb.toString();
    }

    private static char pick(String s) {
        return s.charAt(RNG.nextInt(s.length()));
    }

    private static Set<String> loadCommon() {
        try (InputStream in = PasswordPolicy.class.getResourceAsStream("/common-passwords.txt")) {
            if (in == null) {
                return Set.of();
            }
            return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)).lines()
                    .map(String::trim)
                    .filter(s -> !s.isEmpty() && !s.startsWith("#"))
                    .map(String::toLowerCase)
                    .collect(Collectors.toUnmodifiableSet());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
