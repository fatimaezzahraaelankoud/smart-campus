package ma.smartcampus.auth.dto;

import jakarta.validation.constraints.NotNull;
import ma.smartcampus.auth.entity.UserStatus;

public record UpdateStatusRequest(@NotNull UserStatus status) {}
