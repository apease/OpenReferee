package org.openreferee.user;

import jakarta.validation.Valid;
import org.openreferee.audit.AuditAction;
import org.openreferee.common.PageResponse;
import org.openreferee.common.Paging;
import org.openreferee.security.AccessService;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** User management for administrators. */
@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final AppUserRepository users;
    private final UserService userService;
    private final AccessService access;

    public AdminUserController(AppUserRepository users, UserService userService, AccessService access) {
        this.users = users;
        this.userService = userService;
        this.access = access;
    }

    @GetMapping
    public PageResponse<UserDto> listUsers(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        access.requireAdmin();
        return PageResponse.of(
                users.search(q.trim(), Paging.of(page, size, Sort.by("email"))), UserDto::of);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserDto createUser(@Valid @RequestBody CreateUserRequest req) {
        access.requireAdmin();
        return UserDto.of(userService.create(
                req.email(), req.displayName(), req.password(), req.systemAdmin(), AuditAction.USER_CREATED));
    }

    @PatchMapping("/{userId}")
    public UserDto updateUser(@PathVariable long userId, @Valid @RequestBody UpdateUserRequest req) {
        long actorId = access.requireAdmin().id();
        return UserDto.of(userService.update(actorId, userId, req));
    }
}
