package com.tour.backend.controller;

import com.tour.backend.model.UserAuthRequest;
import com.tour.backend.model.UserRegisterRequest;
import com.tour.backend.model.UserSummary;
import com.tour.backend.model.UserUpdateRequest;
import com.tour.backend.service.UserService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public List<UserSummary> list() {
        return userService.list();
    }

    @PostMapping("/login")
    public UserSummary login(@Valid @RequestBody UserAuthRequest request) {
        return userService.login(request);
    }

    @PostMapping("/register")
    public UserSummary register(@Valid @RequestBody UserRegisterRequest request) {
        return userService.register(request);
    }

    @GetMapping("/{userId}")
    public UserSummary get(@PathVariable String userId) {
        return userService.getById(userId);
    }

    @PutMapping("/{userId}")
    public UserSummary update(@PathVariable String userId, @Valid @RequestBody UserUpdateRequest request) {
        return userService.update(userId, request);
    }
}
