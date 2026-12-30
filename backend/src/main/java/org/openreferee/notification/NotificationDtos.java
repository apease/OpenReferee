package org.openreferee.notification;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

public final class NotificationDtos {

    private NotificationDtos() {}

    public record NotificationDto(
            long id,
            NotificationKind kind,
            String subject,
            String body,
            @Schema(nullable = true) String link,
            Instant createdAt,
            @Schema(nullable = true) Instant readAt) {

        static NotificationDto of(Notification n) {
            return new NotificationDto(n.getId(), n.getKind(), n.getSubject(), n.getBody(), n.getLink(),
                    n.getCreatedAt(), n.getReadAt());
        }
    }

    public record InboxDto(long unread, List<NotificationDto> items) {}
}
