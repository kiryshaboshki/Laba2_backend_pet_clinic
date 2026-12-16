package app.service;

import app.domain.Role;
import app.domain.User;
import app.exception.BadRequestException;
import app.exception.ConflictException;
import app.exception.NotFoundException;
import app.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class UserService {

    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{3,50}$");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public User register(String username, String password) {
        if (username == null || username.isBlank()) {
            throw new BadRequestException("Username must not be empty");
        }
        String normalizedUsername = username.trim();
        if (!USERNAME_PATTERN.matcher(normalizedUsername).matches()) {
            throw new BadRequestException("Username must be 3-50 characters and contain only letters, digits, '.', '_', '-'");
        }
        if (password == null || password.isBlank() || password.length() < 4 || password.length() > 100) {
            throw new BadRequestException("Password must be between 4 and 100 characters");
        }

        if (userRepository.existsByUsername(normalizedUsername)) {
            throw new ConflictException("Username already exists: " + normalizedUsername);
        }

        User user = new User(null, normalizedUsername, passwordEncoder.encode(password), Role.USER);
        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("Username already exists: " + normalizedUsername);
        }
    }

    public User getByUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new NotFoundException("User not found");
        }
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new NotFoundException("User not found: " + username));
    }

    public User get(String id) {
        return userRepository.findById(parseId(id))
                .orElseThrow(() -> new NotFoundException("User not found: " + id));
    }

    public List<User> listAll() {
        return userRepository.findAll();
    }

    @Transactional
    public User updateRole(String id, Role newRole) {
        if (newRole == null) {
            throw new BadRequestException("Role must not be null");
        }
        User user = get(id);
        if (user.getRole() == Role.ADMIN && newRole != Role.ADMIN && userRepository.countByRole(Role.ADMIN) <= 1) {
            throw new ConflictException("Cannot remove role from the last administrator");
        }
        user.setRole(newRole);
        return userRepository.save(user);
    }

    private UUID parseId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new NotFoundException("User not found: " + id);
        }
    }
}
