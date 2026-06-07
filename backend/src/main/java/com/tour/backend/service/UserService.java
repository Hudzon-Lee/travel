package com.tour.backend.service;

import com.tour.backend.model.User;
import com.tour.backend.model.UserAuthRequest;
import com.tour.backend.model.UserRegisterRequest;
import com.tour.backend.model.UserSummary;
import com.tour.backend.model.UserUpdateRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
public class UserService {

    private final DataStore dataStore;

    public UserService(DataStore dataStore) {
        this.dataStore = dataStore;
    }

    public List<UserSummary> list() {
        return dataStore.users().stream()
                .sorted(Comparator.comparing(User::role).thenComparing(User::displayName))
                .map(this::toSummary)
                .toList();
    }

    public UserSummary login(UserAuthRequest request) {
        String username = normalize(request.username());
        User user = dataStore.findUserByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在"));
        if (!user.password().equals(request.password())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密码错误");
        }
        return toSummary(user);
    }

    public UserSummary register(UserRegisterRequest request) {
        String username = normalize(request.username());
        String displayName = normalize(request.displayName());
        String email = normalize(request.email());
        validateNewUser(username, request.password(), displayName, email);
        if (dataStore.findUserByUsername(username).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "用户名已存在");
        }
        if (displayNameExists(displayName, null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "昵称已存在");
        }
        if (!email.isBlank() && emailExists(email, null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "邮箱已被使用");
        }
        User user = new User(
                dataStore.nextUserId(),
                username,
                request.password(),
                displayName,
                email,
                "普通用户",
                request.interests() == null ? List.of() : request.interests(),
                request.bio() == null ? "" : request.bio()
        );
        dataStore.addUser(user);
        return toSummary(user);
    }

    public UserSummary getById(String userId) {
        return dataStore.findUserById(userId).map(this::toSummary)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在"));
    }

    public UserSummary update(String userId, UserUpdateRequest request) {
        String displayName = normalize(request.displayName());
        String email = normalize(request.email());
        if (displayName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "昵称不能为空");
        }
        if (displayNameExists(displayName, userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "昵称已存在");
        }
        if (!email.isBlank() && emailExists(email, userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "邮箱已被使用");
        }
        for (int i = 0; i < dataStore.users().size(); i++) {
            User current = dataStore.users().get(i);
            if (current.id().equals(userId)) {
                User updated = new User(
                        current.id(),
                        current.username(),
                        current.password(),
                        displayName,
                        email,
                        current.role(),
                        request.interests() == null ? List.of() : request.interests(),
                        request.bio() == null ? "" : request.bio()
                );
                dataStore.updateUser(updated);
                return toSummary(updated);
            }
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在");
    }

    public UserSummary toSummary(User user) {
        return new UserSummary(
                user.id(),
                user.username(),
                user.displayName(),
                user.email(),
                user.role(),
                user.interests(),
                user.bio()
        );
    }

    private void validateNewUser(String username, String password, String displayName, String email) {
        if (username.length() < 3) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "用户名至少需要 3 个字符");
        }
        if (!username.matches("[A-Za-z0-9_\\-]+")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "用户名只能包含字母、数字、下划线或短横线");
        }
        if (password == null || password.length() < 6) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密码至少需要 6 位");
        }
        if (displayName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "昵称不能为空");
        }
        if (!email.isBlank() && !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "邮箱格式不正确");
        }
    }

    private boolean displayNameExists(String displayName, String exceptUserId) {
        return dataStore.users().stream().anyMatch(user ->
                !user.id().equals(exceptUserId) && user.displayName().equalsIgnoreCase(displayName)
        );
    }

    private boolean emailExists(String email, String exceptUserId) {
        String normalized = email.toLowerCase(Locale.ROOT);
        return dataStore.users().stream().anyMatch(user ->
                !user.id().equals(exceptUserId) && user.email() != null && user.email().toLowerCase(Locale.ROOT).equals(normalized)
        );
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim();
    }
}
