package org.openreferee.user;

import org.openreferee.audit.AuditAction;
import org.openreferee.common.OpenRefereeProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Creates the configured administrator on start-up when no enabled administrator exists yet. If
 * every administrator is locked out, the configured one is unlocked instead, since nobody else
 * could approve it.
 */
@Component
public class BootstrapAdmin implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdmin.class);

    private final OpenRefereeProperties properties;
    private final AppUserRepository users;
    private final UserService userService;
    private final AccountService accounts;

    public BootstrapAdmin(
            OpenRefereeProperties properties, AppUserRepository users, UserService userService, AccountService accounts) {
        this.properties = properties;
        this.users = users;
        this.userService = userService;
        this.accounts = accounts;
    }

    @Override
    public void run(ApplicationArguments args) {
        var bootstrap = properties.bootstrap();
        if (bootstrap != null) {
            accounts.unlockConfiguredAdmin(bootstrap.adminEmail());
        }
        if (users.existsBySystemAdminTrueAndEnabledTrue()) {
            return;
        }
        if (bootstrap == null || isBlank(bootstrap.adminEmail()) || isBlank(bootstrap.adminPassword())) {
            log.warn("No administrator exists. Set OPENREFEREE_ADMIN_EMAIL and OPENREFEREE_ADMIN_PASSWORD"
                    + " to create one on start-up.");
            return;
        }
        String name = isBlank(bootstrap.adminName()) ? "Administrator" : bootstrap.adminName();
        userService.create(
                bootstrap.adminEmail(), name, bootstrap.adminPassword(), true, AuditAction.BOOTSTRAP_ADMIN);
        log.info("Created administrator {}", bootstrap.adminEmail());
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
