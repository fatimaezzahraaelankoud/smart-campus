package ma.smartcampus.auth.mapper;

import ma.smartcampus.auth.dto.UserResponse;
import ma.smartcampus.auth.entity.User;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface UserMapper {
    /** passwordHash n'existe pas dans UserResponse : il ne peut jamais sortir dans une réponse. */
    UserResponse toResponse(User user);
}
