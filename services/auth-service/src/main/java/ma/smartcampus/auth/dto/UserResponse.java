package ma.smartcampus.auth.dto;

import java.time.Instant;
import java.util.UUID;
import ma.smartcampus.auth.entity.Role;
import ma.smartcampus.auth.entity.UserStatus;

public record UserResponse(UUID id, String email, Role role, UserStatus status,
                           Instant lastLoginAt, Instant createdAt) {}
