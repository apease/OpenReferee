package org.openreferee.notification;

import java.time.Instant;
import org.openreferee.common.Errors;
import org.openreferee.common.Paging;
import org.openreferee.notification.NotificationDtos.InboxDto;
import org.openreferee.notification.NotificationDtos.NotificationDto;
import org.openreferee.security.AccessService;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The current user's in-app inbox. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationRepository notifications;
    private final AccessService access;

    public NotificationController(NotificationRepository notifications, AccessService access) {
        this.notifications = notifications;
        this.access = access;
    }

    @GetMapping
    public InboxDto listNotifications(@RequestParam(defaultValue = "50") int size) {
        long userId = access.currentUser().id();
        var page = notifications.findByUserIdOrderByCreatedAtDesc(userId, Paging.of(0, size, Sort.unsorted()));
        return new InboxDto(notifications.countByUserIdAndReadAtIsNull(userId),
                page.getContent().stream().map(NotificationDto::of).toList());
    }

    @PostMapping("/{notificationId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void markNotificationRead(@PathVariable long notificationId) {
        long userId = access.currentUser().id();
        notifications.findById(notificationId)
                .filter(n -> n.getUserId() != null && n.getUserId() == userId)
                .orElseThrow(() -> Errors.notFound("Notification"))
                .markRead(Instant.now());
    }

    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void markAllNotificationsRead() {
        notifications.markAllRead(access.currentUser().id(), Instant.now());
    }
}
