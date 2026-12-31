package org.openreferee.security;

import io.swagger.v3.oas.annotations.Parameter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.Comparator;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.common.OpenRefereeProperties;
import org.openreferee.security.AuthDtos.ChangePasswordRequest;
import org.openreferee.security.AuthDtos.CsrfTokenDto;
import org.openreferee.security.AuthDtos.LoginRequest;
import org.openreferee.security.AuthDtos.MeDto;
import org.openreferee.security.AuthDtos.RegisterRequest;
import org.openreferee.security.AuthDtos.VenueRoleDto;
import org.openreferee.user.AppUser;
import org.openreferee.user.UserDto;
import org.openreferee.user.UserService;
import org.openreferee.venue.RoleAssignment;
import org.openreferee.venue.RoleAssignmentRepository;
import org.openreferee.venue.Venue;
import org.openreferee.venue.VenueRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository contextRepository;
    private final UserService userService;
    private final RoleAssignmentRepository roles;
    private final VenueRepository venues;
    private final AccessService access;
    private final AuditService audit;
    private final OpenRefereeProperties properties;
    private final CsrfTokenRepository csrfTokens;
    private final LoginThrottle throttle;

    public AuthController(
            AuthenticationManager authenticationManager,
            SecurityContextRepository contextRepository,
            UserService userService,
            RoleAssignmentRepository roles,
            VenueRepository venues,
            AccessService access,
            AuditService audit,
            OpenRefereeProperties properties,
            CsrfTokenRepository csrfTokens,
            LoginThrottle throttle) {
        this.authenticationManager = authenticationManager;
        this.contextRepository = contextRepository;
        this.userService = userService;
        this.roles = roles;
        this.venues = venues;
        this.access = access;
        this.audit = audit;
        this.properties = properties;
        this.csrfTokens = csrfTokens;
        this.throttle = throttle;
    }

    /**
     * Issues the CSRF token; the client sends it back in the named header on every change. Signing
     * in clears it, so the client fetches a new one afterwards.
     */
    @GetMapping("/csrf")
    public CsrfTokenDto csrf(@Parameter(hidden = true) CsrfToken token) {
        return new CsrfTokenDto(token.getHeaderName(), token.getToken());
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserDto register(@Valid @RequestBody RegisterRequest req) {
        if (!properties.registrationOpen()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Registration is closed");
        }
        return UserDto.of(userService.create(
                req.email(), req.displayName(), req.password(), false, AuditAction.USER_REGISTERED));
    }

    @PostMapping("/login")
    public MeDto login(
            @Valid @RequestBody LoginRequest req, HttpServletRequest request, HttpServletResponse response) {
        throttle.check(AppUser.normalizeEmail(req.email()), request.getRemoteAddr());
        Authentication auth;
        try {
            auth = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(req.email(), req.password()));
        } catch (AuthenticationException e) {
            audit.recordIndependently(null, AppUser.normalizeEmail(req.email()), AuditAction.LOGIN_FAILED,
                    null, null, null, false, Map.of("reason", e.getClass().getSimpleName()));
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }
        request.getSession(true);
        request.changeSessionId();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
        csrfTokens.saveToken(null, request, response);
        AppUserPrincipal user = (AppUserPrincipal) auth.getPrincipal();
        audit.recordIndependently(user.id(), user.email(), AuditAction.LOGIN, null, "USER", user.id(), false,
                Map.of());
        return me(user);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        AppUserPrincipal user = access.currentUser();
        audit.recordIndependently(user.id(), user.email(), AuditAction.LOGOUT, null, "USER", user.id(), false,
                Map.of());
        new SecurityContextLogoutHandler()
                .logout(request, response, SecurityContextHolder.getContext().getAuthentication());
    }

    @GetMapping("/me")
    public MeDto getMe() {
        return me(access.currentUser());
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody ChangePasswordRequest req) {
        userService.changePassword(access.currentUser().id(), req.currentPassword(), req.newPassword());
    }

    private MeDto me(AppUserPrincipal user) {
        var assignments = roles.findByUserId(user.id());
        Map<Long, Venue> byId = venues.findAllById(assignments.stream().map(RoleAssignment::getVenueId).toList())
                .stream()
                .collect(Collectors.toMap(Venue::getId, Function.identity()));
        var venueRoles = assignments.stream()
                .map(a -> {
                    Venue v = byId.get(a.getVenueId());
                    return new VenueRoleDto(
                            v.getId(), v.getSlug(), v.getName(), v.getKind(), v.getImageKey() != null, a.getRole());
                })
                .sorted(Comparator.comparing(VenueRoleDto::venueName).thenComparing(VenueRoleDto::role))
                .toList();
        return new MeDto(user.id(), user.email(), user.displayName(), user.systemAdmin(), venueRoles);
    }
}
