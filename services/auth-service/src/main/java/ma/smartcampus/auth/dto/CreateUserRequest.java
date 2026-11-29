package ma.smartcampus.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import ma.smartcampus.auth.entity.Role;

public record CreateUserRequest(@NotBlank @Email String email, @NotNull Role role, String temporaryPassword) {}
