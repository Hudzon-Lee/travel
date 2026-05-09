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
        User user = dataStore.findUserByUsername(request.username())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在"));
        if (!user.password().equals(request.password())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密码错误");
        }
        return toSummary(user);
    }

    public UserSummary register(UserRegisterRequest request) {
        if (dataStore.findUserByUsername(request.username()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "用户名已存在");
        }
        User user = new User(
                dataStore.nextUserId(),
                request.username(),
                request.password(),
                request.displayName(),
                request.email(),
                "游客",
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
        for (int i = 0; i < dataStore.users().size(); i++) {
            User current = dataStore.users().get(i);
            if (current.id().equals(userId)) {
                User updated = new User(
                        current.id(),
                        current.username(),
                        current.password(),
                        request.displayName(),
                        request.email(),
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
}
