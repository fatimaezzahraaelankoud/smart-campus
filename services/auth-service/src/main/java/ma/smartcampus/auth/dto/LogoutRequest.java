package ma.smartcampus.auth.dto;

/** Corps optionnel : sans refreshToken, toutes les sessions de l'utilisateur sont révoquées. */
public record LogoutRequest(String refreshToken) {}
