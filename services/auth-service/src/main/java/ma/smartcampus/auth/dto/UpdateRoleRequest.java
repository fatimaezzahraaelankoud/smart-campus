package ma.smartcampus.auth.dto;

import jakarta.validation.constraints.NotNull;
import ma.smartcampus.auth.entity.Role;

public record UpdateRoleRequest(@NotNull Role role) {}
