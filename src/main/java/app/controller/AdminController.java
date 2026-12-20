package app.controller;

import app.controller.AuthController.UserResponse;
import app.domain.Role;
import app.exception.BadRequestException;
import app.service.UserService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/admin")
@SuppressWarnings("unused")
public class AdminController {

    private final UserService userService;

    public AdminController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/users")
    public List<UserResponse> listUsers() {
        return userService.listAll().stream()
                .map(UserResponse::from)
                .toList();
    }

    @PatchMapping("/users/{id}/role")
    public UserResponse updateRole(@PathVariable String id, @RequestBody RoleRequest request) {
        if (request == null || request.role() == null) {
            throw new BadRequestException("Role must not be null");
        }
        return UserResponse.from(userService.updateRole(id, request.role()));
    }

    public record RoleRequest(Role role) {}
}
