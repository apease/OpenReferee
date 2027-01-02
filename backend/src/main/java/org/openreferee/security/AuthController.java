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
import org.openreferee.common.Errors;
import org.openreferee.common.OpenRefereeProperties;
import org.openreferee.security.AuthDtos.ChangePasswordRequest;
import org.openreferee.security.AuthDtos.CompletePasswordResetRequest;
import org.openreferee.security.AuthDtos.ConfirmRegistrationRequest;
import org.openreferee.security.AuthDtos.NoticeDto;
import org.openreferee.security.AuthDtos.PasswordResetRequest;
import org.openreferee.security.AuthDtos.PasswordResetResultDto;
import org.openreferee.security.AuthDtos.CsrfTokenDto;
import org.openreferee.security.AuthDtos.LoginRequest;
import org.openreferee.security.AuthDtos.MeDto;
import org.openreferee.security.AuthDtos.RegisterRequest;
import org.openreferee.security.AuthDtos.VenueRoleDto;
import org.openreferee.security.AuthDtos.ViewAsDto;
import org.openreferee.security.AuthDtos.ViewAsRequest;
import org.openreferee.user.AccountService;
import org.openreferee.user.AppUser;
import org.openreferee.user.UserDto;
import org.openreferee.user.UserService;
import org.openreferee.venue.RoleAssignment;
import org.openreferee.venue.RoleAssignmentRepository;
import org.openreferee.venue.Venue;
import org.openreferee.venue.VenueRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.DeleteMapping;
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

    static final String INVALID_LOGIN = "Invalid email or password";
    static final String CHECK_EMAIL =
            "Check your email. If the address can be used, a message with a link is on its way.";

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
    private final AccountService accounts;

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
            LoginThrottle throttle,
            AccountService accounts) {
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
        this.accounts = accounts;
    }

    /**
     * Issues the CSRF token; the client sends it back in the named header on every change. Signing
     * in clears it, so the client fetches a new one afterwards.
     */
    @GetMapping("/csrf")
    public CsrfTokenDto csrf(@Parameter(hidden = true) CsrfToken token) {
        return new CsrfTokenDto(token.getHeaderName(), token.getToken());
    }

    /**
     * Starts a registration: a confirmation link is emailed and the account is created only once
     * it is used. The answer is the same whether or not the address already has an account.
     */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public NoticeDto register(@Valid @RequestBody RegisterRequest req) {
        if (!properties.registrationOpen()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Registration is closed");
        }
        accounts.requestRegistration(req.email(), req.displayName(), req.password());
        return new NoticeDto(CHECK_EMAIL);
    }

    /** Creates the account from the emailed link, given the password chosen when registering. */
    @PostMapping("/register/confirm")
    @ResponseStatus(HttpStatus.CREATED)
    public UserDto confirmRegistration(@Valid @RequestBody ConfirmRegistrationRequest req) {
        if (!properties.registrationOpen()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Registration is closed");
        }
        return UserDto.of(accounts.completeRegistration(req.token(), req.password()));
    }

    /** Emails a password-reset link if the address has an account; the answer is the same either way. */
    @PostMapping("/password-reset")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public NoticeDto requestPasswordReset(@Valid @RequestBody PasswordResetRequest req) {
        accounts.requestPasswordReset(req.email());
        return new NoticeDto(CHECK_EMAIL);
    }

    /** Sets a new password from the emailed link. A locked account then awaits an administrator. */
    @PostMapping("/password-reset/confirm")
    public PasswordResetResultDto completePasswordReset(@Valid @RequestBody CompletePasswordResetRequest req) {
        return new PasswordResetResultDto(accounts.completePasswordReset(req.token(), req.newPassword()));
    }

    @PostMapping("/login")
    public MeDto login(
            @Valid @RequestBody LoginRequest req, HttpServletRequest request, HttpServletResponse response) {
        String email = AppUser.normalizeEmail(req.email());
        throttle.check(request.getRemoteAddr());
        Authentication auth;
        try {
            auth = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(req.email(), req.password()));
        } catch (AuthenticationException e) {
            audit.recordIndependently(null, email, AuditAction.LOGIN_FAILED,
                    null, null, null, false, Map.of("reason", e.getClass().getSimpleName()));
            if (e instanceof BadCredentialsException) {
                accounts.recordFailedLogin(email, request.getRemoteAddr());
            }
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, INVALID_LOGIN);
        }
        // Checked only after the password, so a locked account answers exactly like a wrong password.
        AppUserPrincipal signedIn = (AppUserPrincipal) auth.getPrincipal();
        if (accounts.isLocked(signedIn.id())) {
            audit.recordIndependently(null, email, AuditAction.LOGIN_FAILED, null, null, null, false,
                    Map.of("reason", "AccountLocked"));
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, INVALID_LOGIN);
        }
        accounts.recordSuccessfulLogin(signedIn.id());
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
        var assignments = access.venueRoles(user.id());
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
        ViewAsDto viewingAs = user.viewAs() == null
                ? null
                : new ViewAsDto(user.viewAs().venueId(), byId.get(user.viewAs().venueId()).getName(), user.viewAs().role());
        return new MeDto(user.id(), user.email(), user.displayName(), user.systemAdmin(), venueRoles, viewingAs);
    }

    /**
     * Lets an administrator see the site as a holder of one role in one venue, with that role's
     * permissions and none of their own, until they stop. The choice lasts for the session.
     */
    @PostMapping("/view-as")
    public MeDto startViewAs(@Valid @RequestBody ViewAsRequest req, HttpServletRequest request) {
        AppUserPrincipal user = access.currentUser();
        if (!user.actualAdmin()) {
            throw new AccessDeniedException("Administrator access required");
        }
        Venue venue = venues.findById(req.venueId()).orElseThrow(() -> Errors.notFound("Venue"));
        ViewAs choice = new ViewAs(venue.getId(), req.role());
        request.getSession().setAttribute(ViewAs.SESSION_ATTRIBUTE, choice);
        audit.record(AuditAction.VIEW_AS_STARTED, venue.getId(), "USER", user.id(), Map.of("role", req.role()));
        AppUserPrincipal viewing = user.viewingAs(choice);
        setPrincipal(viewing);
        return me(viewing);
    }

    /** Returns an administrator viewing the site as another role to their own role. */
    @DeleteMapping("/view-as")
    public MeDto stopViewAs(HttpServletRequest request) {
        AppUserPrincipal user = access.currentUser();
        if (user.viewAs() == null) {
            return me(user);
        }
        request.getSession().removeAttribute(ViewAs.SESSION_ATTRIBUTE);
        AppUserPrincipal restored = AppUserPrincipal.of(userService.get(user.id()));
        setPrincipal(restored);
        audit.record(AuditAction.VIEW_AS_ENDED, user.viewAs().venueId(), "USER", user.id(),
                Map.of("role", user.viewAs().role()));
        return me(restored);
    }

    /** Uses the principal for the rest of this request; the session keeps the signed-in one. */
    private static void setPrincipal(AppUserPrincipal principal) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        SecurityContextHolder.setContext(context);
    }
}
