package org.openreferee.user;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.openreferee.audit.AuditAction;
import org.openreferee.common.PageResponse;
import org.openreferee.common.Paging;
import org.openreferee.security.AccessService;
import org.openreferee.venue.UserVenueRoleDto;
import org.openreferee.venue.VenueService;
import org.springframework.data.domain.Page;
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
    private final VenueService venues;
    private final AccountService accounts;

    public AdminUserController(
            AppUserRepository users,
            UserService userService,
            AccessService access,
            VenueService venues,
            AccountService accounts) {
        this.users = users;
        this.userService = userService;
        this.access = access;
        this.venues = venues;
        this.accounts = accounts;
    }

    @GetMapping
    public PageResponse<UserDto> listUsers(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        access.requireAdmin();
        Page<AppUser> found = users.search(q.trim(), Paging.of(page, size, Sort.by("email")));
        Map<Long, List<UserVenueRoleDto>> roles =
                venues.rolesOfUsers(found.getContent().stream().map(AppUser::getId).toList());
        return PageResponse.of(found, u -> UserDto.of(u, roles.getOrDefault(u.getId(), List.of())));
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
        AppUser user = userService.update(actorId, userId, req);
        return UserDto.of(user, venues.rolesOfUsers(List.of(userId)).getOrDefault(userId, List.of()));
    }

    /**
     * Approves the new password of a locked account and reopens it. The owner must first have set
     * a new password with an emailed reset link, or an administrator must have set one.
     */
    @PostMapping("/{userId}/unlock")
    public UserDto unlockUser(@PathVariable long userId) {
        access.requireAdmin();
        AppUser user = accounts.approveUnlock(userId);
        return UserDto.of(user, venues.rolesOfUsers(List.of(userId)).getOrDefault(userId, List.of()));
    }
}
