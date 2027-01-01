package org.openreferee.security;

import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import org.openreferee.user.AppUser;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * The signed-in user. It is reloaded from the database on every request by {@link CurrentUserFilter},
 * so a disabled account or a removed administrator flag takes effect immediately.
 *
 * @param systemAdmin whether the user has administrator powers for this request; false while an
 *     administrator is viewing the site as another role
 * @param viewAs the role an administrator is viewing the site as, or null
 */
public record AppUserPrincipal(
        long id,
        String email,
        String displayName,
        boolean systemAdmin,
        boolean enabled,
        String passwordHash,
        ViewAs viewAs)
        implements UserDetails, Serializable {

    public static AppUserPrincipal of(AppUser u) {
        return new AppUserPrincipal(
                u.getId(), u.getEmail(), u.getDisplayName(), u.isSystemAdmin(), u.isEnabled(), u.getPasswordHash(),
                null);
    }

    /** This administrator, seeing the site as the given role instead. */
    AppUserPrincipal viewingAs(ViewAs choice) {
        return new AppUserPrincipal(id, email, displayName, false, enabled, passwordHash, choice);
    }

    /** True if the account is an administrator, whether or not it is viewing as another role. */
    public boolean actualAdmin() {
        return systemAdmin || viewAs != null;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return systemAdmin ? List.of(new SimpleGrantedAuthority("ROLE_ADMIN")) : List.of();
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public String toString() {
        return "AppUserPrincipal[id=" + id + ", email=" + email + "]";
    }
}
