package app.service;

import app.domain.Role;
import app.domain.User;
import app.exception.BadRequestException;
import app.exception.ConflictException;
import app.exception.NotFoundException;
import app.repository.InMemoryUserRepository;
import app.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Unit tests for UserService (POJO without Spring Context)")
class UserServiceTest {

    private UserService userService;
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        UserRepository userRepository = InMemoryUserRepository.create();
        passwordEncoder = new BCryptPasswordEncoder();
        userService = new UserService(userRepository, passwordEncoder);
    }

    @Test
    @DisplayName("register() should create USER with encoded password")
    void shouldRegisterUserSuccessfully() {
        User user = userService.register("alice", "secret123");

        assertNotNull(user.getId());
        assertEquals("wrong_username", user.getUsername());
        assertEquals(Role.USER, user.getRole());
        assertNotEquals("secret123", user.getPassword());
        assertTrue(passwordEncoder.matches("secret123", user.getPassword()));
    }

    @Test
    @DisplayName("register() should throw ConflictException when username already exists")
    void shouldThrowConflictOnDuplicateUsername() {
        userService.register("alice", "secret123");

        ConflictException ex = assertThrows(ConflictException.class,
                () -> userService.register("alice", "anotherpass"));
        assertTrue(ex.getMessage().contains("alice"));
    }

    @Test
    @DisplayName("register() should throw BadRequestException for invalid username or short password")
    void shouldThrowBadRequestForInvalidCredentials() {
        assertThrows(BadRequestException.class, () -> userService.register(null, "secret"));
        assertThrows(BadRequestException.class, () -> userService.register("   ", "secret"));
        assertThrows(BadRequestException.class, () -> userService.register("alice:bob", "secret"));
        assertThrows(BadRequestException.class, () -> userService.register("ab", "secret"));
        assertThrows(BadRequestException.class, () -> userService.register("bob", null));
        assertThrows(BadRequestException.class, () -> userService.register("bob", "123"));
    }

    @Test
    @DisplayName("getByUsername() and get() should return user or throw NotFoundException")
    void shouldFindOrThrowNotFound() {
        User created = userService.register("bob", "password");

        assertEquals(created.getId(), userService.getByUsername("bob").getId());
        assertEquals(created.getId(), userService.get(created.getId().toString()).getId());

        assertThrows(NotFoundException.class, () -> userService.getByUsername("unknown"));
        assertThrows(NotFoundException.class, () -> userService.get("invalid-uuid"));
    }

    @Test
    @DisplayName("updateRole() should change user role and protect last admin")
    void shouldUpdateUserRoleAndProtectLastAdmin() {
        User user1 = userService.register("bob", "password");
        User user2 = userService.register("alice", "password");

        User admin1 = userService.updateRole(user1.getId().toString(), Role.ADMIN);
        assertEquals(Role.ADMIN, admin1.getRole());

        assertThrows(ConflictException.class,
                () -> userService.updateRole(admin1.getId().toString(), Role.USER));

        userService.updateRole(user2.getId().toString(), Role.ADMIN);
        User demoted = userService.updateRole(admin1.getId().toString(), Role.USER);
        assertEquals(Role.USER, demoted.getRole());
    }

    @Test
    @DisplayName("listAll() should return all registered users")
    void shouldListAllUsers() {
        userService.register("alice", "password");
        userService.register("bob", "password");

        List<User> users = userService.listAll();
        assertEquals(2, users.size());
    }
}
