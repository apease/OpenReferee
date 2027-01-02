package org.openreferee.notification;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import org.openreferee.common.OpenRefereeProperties;
import org.openreferee.user.AppUser;
import org.openreferee.user.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Queues notifications. Callers do this inside the transaction of the action being reported, so
 * the notification exists exactly when the action committed.
 */
@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final AppUserRepository users;
    private final OpenRefereeProperties properties;

    public NotificationService(
            NotificationRepository notifications, AppUserRepository users, OpenRefereeProperties properties) {
        this.notifications = notifications;
        this.users = users;
        this.properties = properties;
    }

    /**
     * Notifies a user.
     *
     * @param path the page in the app this is about, such as {@code /submissions/4}
     */
    @Transactional
    public void notify(AppUser user, NotificationKind kind, String subject, String body, String path) {
        notifications.save(new Notification(user.getId(), user.getEmail(), kind, subject, body, path));
    }

    /**
     * Notifies each address once. Addresses that belong to an account also reach that user's inbox;
     * others receive email only.
     */
    @Transactional
    public void notifyEmails(Collection<String> emails, NotificationKind kind, String subject, String body, String path) {
        Map<String, String> unique = new LinkedHashMap<>();
        emails.forEach(e -> unique.putIfAbsent(AppUser.normalizeEmail(e), e));
        for (String email : unique.keySet()) {
            Long userId = users.findByEmail(email).map(AppUser::getId).orElse(null);
            notifications.save(new Notification(userId, email, kind, subject, body, path));
        }
    }

    /**
     * Sends an email that never appears in any inbox, for messages carrying a secret link: someone
     * signed in to the account must not be able to read a reset link meant for its owner.
     */
    @Transactional
    public void emailOnly(String email, NotificationKind kind, String subject, String body, String path) {
        notifications.save(new Notification(null, AppUser.normalizeEmail(email), kind, subject, body, path));
    }

    /** Notifies every enabled administrator. */
    @Transactional
    public void notifyAdmins(NotificationKind kind, String subject, String body, String path) {
        users.findBySystemAdminTrueAndEnabledTrue().forEach(admin -> notify(admin, kind, subject, body, path));
    }

    /** The absolute address of a page in the app, for use in email. */
    public String url(String path) {
        String base = properties.publicUrl() == null ? "" : properties.publicUrl().replaceAll("/+$", "");
        return base + path;
    }
}
