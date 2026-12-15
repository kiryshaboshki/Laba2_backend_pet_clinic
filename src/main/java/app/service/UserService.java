package app.service;

import app.domain.Role;
import app.domain.User;
import app.exception.BadRequestException;
import app.exception.ConflictException;
import app.exception.NotFoundException;
import app.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class UserService {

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
        if (password == null || password.isBlank() || password.length() < 4) {
            throw new BadRequestException("Password must be at least 4 characters");
        }

        String normalizedUsername = username.trim();
        if (userRepository.existsByUsername(normalizedUsername)) {
            throw new ConflictException("Username already exists: " + normalizedUsername);
        }

        User user = new User(null, normalizedUsername, passwordEncoder.encode(password), Role.USER);
        return userRepository.save(user);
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
