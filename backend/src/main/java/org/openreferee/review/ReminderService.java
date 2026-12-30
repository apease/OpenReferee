package org.openreferee.review;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import org.openreferee.notification.NotificationKind;
import org.openreferee.notification.NotificationService;
import org.openreferee.user.AppUser;
import org.openreferee.user.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reminds reviewers of approaching deadlines and tells them, and the inviting editor, when a review
 * is overdue. Each is sent once per deadline; changing a deadline re-arms both.
 */
@Service
public class ReminderService {

    /** How long before the deadline the reminder goes out. */
    static final Duration REMINDER_LEAD = Duration.ofDays(3);

    private static final EnumSet<AssignmentStatus> OPEN = EnumSet.of(AssignmentStatus.INVITED, AssignmentStatus.ACCEPTED);

    private final ReviewAssignmentRepository assignments;
    private final ReviewService reviews;
    private final AppUserRepository users;
    private final NotificationService notifications;

    public ReminderService(
            ReviewAssignmentRepository assignments,
            ReviewService reviews,
            AppUserRepository users,
            NotificationService notifications) {
        this.assignments = assignments;
        this.reviews = reviews;
        this.users = users;
        this.notifications = notifications;
    }

    /** Sends the reminders and overdue notices due at the given time, returning how many went out. */
    @Transactional
    public int run(Instant now) {
        int sent = 0;
        for (ReviewAssignment a : assignments.findDueForReminder(now, now.plus(REMINDER_LEAD), OPEN)) {
            AppUser reviewer = users.findById(a.getReviewerId()).orElseThrow();
            String action = a.getStatus() == AssignmentStatus.INVITED ? "respond to the invitation to review"
                    : "submit your review of";
            notifications.notify(reviewer, NotificationKind.REVIEW_REMINDER,
                    "Reminder: review due " + ReviewService.day(a.getDueAt()),
                    "Please %s \"%s\" by %s.".formatted(action, reviews.titleOf(a), ReviewService.day(a.getDueAt())),
                    ReviewService.reviewPath(a));
            a.markReminderSent(now);
            sent++;
        }
        for (ReviewAssignment a : assignments.findNewlyOverdue(now, OPEN)) {
            AppUser reviewer = users.findById(a.getReviewerId()).orElseThrow();
            String title = reviews.titleOf(a);
            notifications.notify(reviewer, NotificationKind.REVIEW_OVERDUE, "Overdue review: " + title,
                    "Your review of \"%s\" was due %s. Please complete it, or reply to the editor if you cannot."
                            .formatted(title, ReviewService.day(a.getDueAt())),
                    ReviewService.reviewPath(a));
            if (a.getInvitedBy() != null) {
                users.findById(a.getInvitedBy()).filter(AppUser::isEnabled).ifPresent(editor ->
                        notifications.notify(editor, NotificationKind.REVIEW_OVERDUE, "Overdue review: " + title,
                                "%s's review of \"%s\" was due %s.".formatted(reviewer.getDisplayName(), title,
                                        ReviewService.day(a.getDueAt())),
                                null));
            }
            a.markOverdueNoticeSent(now);
            sent++;
        }
        return sent;
    }
}
