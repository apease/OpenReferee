package org.openreferee.security;

import org.openreferee.user.AppUser;
import org.openreferee.user.AppUserRepository;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class AppUserDetailsService implements UserDetailsService {

    private final AppUserRepository users;

    public AppUserDetailsService(AppUserRepository users) {
        this.users = users;
    }

    @Override
    public AppUserPrincipal loadUserByUsername(String email) {
        return users.findByEmail(AppUser.normalizeEmail(email))
                .map(AppUserPrincipal::of)
                .orElseThrow(() -> new UsernameNotFoundException("No such user"));
    }
}
