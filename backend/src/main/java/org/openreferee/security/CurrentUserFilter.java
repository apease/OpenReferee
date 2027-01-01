package org.openreferee.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Optional;
import org.openreferee.user.AppUser;
import org.openreferee.user.AppUserRepository;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Replaces the session's principal with a fresh copy from the database for this request. A user
 * who has been disabled or deleted is signed out. An administrator who chose to view the site as
 * another role gets that role's principal; the choice is dropped if they are no longer one.
 */
class CurrentUserFilter extends OncePerRequestFilter {

    private final AppUserRepository users;

    CurrentUserFilter(AppUserRepository users) {
        this.users = users;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AppUserPrincipal stale) {
            Optional<AppUser> fresh = users.findById(stale.id()).filter(AppUser::isEnabled);
            if (fresh.isPresent()) {
                AppUserPrincipal principal = AppUserPrincipal.of(fresh.get());
                HttpSession session = request.getSession(false);
                if (session != null && session.getAttribute(ViewAs.SESSION_ATTRIBUTE) instanceof ViewAs choice) {
                    if (principal.systemAdmin()) {
                        principal = principal.viewingAs(choice);
                    } else {
                        session.removeAttribute(ViewAs.SESSION_ATTRIBUTE);
                    }
                }
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                        principal, null, principal.getAuthorities()));
                SecurityContextHolder.setContext(context);
            } else {
                SecurityContextHolder.clearContext();
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
            }
        }
        chain.doFilter(request, response);
    }
}
