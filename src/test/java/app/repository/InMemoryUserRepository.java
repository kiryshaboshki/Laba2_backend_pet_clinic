package app.repository;

import app.domain.User;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryUserRepository {

    public static UserRepository create() {
        Map<UUID, User> storage = new ConcurrentHashMap<>();

        return (UserRepository) Proxy.newProxyInstance(
                UserRepository.class.getClassLoader(),
                new Class<?>[]{UserRepository.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "save", "saveAndFlush" -> {
                        User user = (User) args[0];
                        if (user.getId() == null) {
                            user.setId(UUID.randomUUID());
                        }
                        storage.put(user.getId(), user);
                        yield user;
                    }
                    case "findById" -> {
                        UUID id = (UUID) args[0];
                        yield Optional.ofNullable(storage.get(id));
                    }
                    case "findByUsername" -> {
                        String username = (String) args[0];
                        yield storage.values().stream()
                                .filter(u -> u.getUsername().equals(username))
                                .findFirst();
                    }
                    case "existsByUsername" -> {
                        String username = (String) args[0];
                        yield storage.values().stream()
                                .anyMatch(u -> u.getUsername().equals(username));
                    }
                    case "findAll" -> new ArrayList<>(storage.values());
                    case "deleteAll" -> {
                        storage.clear();
                        yield null;
                    }
                    case "count" -> (long) storage.size();
                    case "countByRole" -> {
                        app.domain.Role role = (app.domain.Role) args[0];
                        yield storage.values().stream()
                                .filter(u -> u.getRole() == role)
                                .count();
                    }
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "InMemoryUserRepository@" + Integer.toHexString(System.identityHashCode(proxy));
                    default -> throw new UnsupportedOperationException("Method " + method.getName() + " is not implemented in InMemoryUserRepository");
                }
        );
    }
}
