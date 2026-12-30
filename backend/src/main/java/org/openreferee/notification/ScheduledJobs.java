package org.openreferee.notification;

import java.time.Instant;
import org.openreferee.review.ReminderService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Background work: sending queued mail and review reminders. Off when {@code openreferee.jobs.enabled} is false. */
@Configuration
@EnableScheduling
@ConditionalOnBooleanProperty(name = "openreferee.jobs.enabled", matchIfMissing = true)
public class ScheduledJobs {

    private final NotificationMailer mailer;
    private final ReminderService reminders;

    public ScheduledJobs(NotificationMailer mailer, ReminderService reminders) {
        this.mailer = mailer;
        this.reminders = reminders;
    }

    /** Drains the mail queue batch by batch, stopping early when a batch has failures. */
    @Scheduled(fixedDelayString = "${openreferee.jobs.mail-interval:15s}")
    void sendMail() {
        Instant now = Instant.now();
        while (mailer.sendDue(now) == mailer.batchSize()) {
            // the batch was full and all sent, so there may be more
        }
    }

    @Scheduled(cron = "${openreferee.jobs.reminder-cron:0 0 * * * *}")
    void sendReminders() {
        reminders.run(Instant.now());
    }
}
