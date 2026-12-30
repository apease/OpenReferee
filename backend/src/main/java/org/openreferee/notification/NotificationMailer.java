package org.openreferee.notification;

import java.time.Instant;
import java.util.List;
import org.openreferee.common.OpenRefereeProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Sends queued notifications by email, retrying failures with growing delays. */
@Service
public class NotificationMailer {

    private static final Logger log = LoggerFactory.getLogger(NotificationMailer.class);

    private final NotificationRepository notifications;
    private final JavaMailSender mail;
    private final NotificationService notificationService;
    private final OpenRefereeProperties.Mail config;

    public NotificationMailer(
            NotificationRepository notifications,
            JavaMailSender mail,
            NotificationService notificationService,
            OpenRefereeProperties properties) {
        this.notifications = notifications;
        this.mail = mail;
        this.notificationService = notificationService;
        this.config = properties.mail();
    }

    public int batchSize() {
        return config.batchSize();
    }

    /** Sends one batch of due mail and returns how many were sent. */
    @Transactional
    public int sendDue(Instant now) {
        List<Notification> due = notifications.lockDue(now, config.batchSize());
        int sent = 0;
        for (Notification n : due) {
            try {
                mail.send(message(n));
                n.markSent(now);
                sent++;
            } catch (MailException e) {
                n.recordFailure(e.getMessage(), now, config.maxAttempts());
                if (n.getFailedAt() != null) {
                    log.error("Giving up on notification {} to {} after {} attempts: {}", n.getId(), n.getToEmail(),
                            n.getAttempts(), e.getMessage());
                } else {
                    log.warn("Could not send notification {}; will retry at {}: {}", n.getId(), n.getNextAttemptAt(),
                            e.getMessage());
                }
            }
        }
        return sent;
    }

    private SimpleMailMessage message(Notification n) {
        var message = new SimpleMailMessage();
        message.setFrom(config.from());
        message.setTo(n.getToEmail());
        message.setSubject(n.getSubject());
        String body = n.getBody();
        if (n.getLink() != null) {
            body += "\n\n" + notificationService.url(n.getLink());
        }
        message.setText(body + "\n\n-- \nOpenReferee\n");
        return message;
    }
}
