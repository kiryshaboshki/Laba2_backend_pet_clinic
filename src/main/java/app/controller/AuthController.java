package app.controller;

import app.domain.Role;
import app.domain.User;
import app.service.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.UUID;

@RestController
@RequestMapping("/auth")
@SuppressWarnings("unused")
public class AuthController {

    private final UserService userService;

    public AuthController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse register(@RequestBody RegisterRequest request) {
        if (request == null) {
            return UserResponse.from(userService.register(null, null));
        }
        return UserResponse.from(userService.register(request.username(), request.password()));
    }

    @GetMapping("/me")
    public UserResponse me(Principal principal) {
        return UserResponse.from(userService.getByUsername(principal.getName()));
    }

    public record RegisterRequest(String username, String password) {}

    public record UserResponse(UUID id, String username, Role role) {
        public static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getUsername(), user.getRole());
        }
    }
}
