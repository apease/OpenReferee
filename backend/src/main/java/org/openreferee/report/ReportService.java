package org.openreferee.report;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.common.Errors;
import org.openreferee.notification.NotificationRepository;
import org.openreferee.report.ReportDtos.FailedMailDto;
import org.openreferee.report.ReportDtos.MailQueueDto;
import org.openreferee.report.ReportDtos.NamedCountDto;
import org.openreferee.report.ReportDtos.ReviewerLoadRowDto;
import org.openreferee.report.ReportDtos.SystemReportDto;
import org.openreferee.report.ReportDtos.VenueReportDto;
import org.openreferee.report.ReportDtos.VenueSummaryDto;
import org.openreferee.security.AccessService;
import org.openreferee.venue.Venue;
import org.openreferee.venue.VenueKind;
import org.openreferee.venue.VenueRole;
import org.openreferee.venue.VenueService;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only figures for administrators and editors, computed with SQL aggregates. Drafts are never
 * counted: they are private to their submitters.
 */
@Service
public class ReportService {

    private final NamedParameterJdbcTemplate jdbc;
    private final VenueService venues;
    private final AccessService access;
    private final NotificationRepository notifications;
    private final AuditService audit;

    public ReportService(
            NamedParameterJdbcTemplate jdbc,
            VenueService venues,
            AccessService access,
            NotificationRepository notifications,
            AuditService audit) {
        this.jdbc = jdbc;
        this.venues = venues;
        this.access = access;
        this.notifications = notifications;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public VenueReportDto venueReport(long venueId) {
        Venue venue = venues.get(venueId);
        access.requireVenueRole(venueId, "view the venue report", VenueRole.EDITOR);
        var p = new MapSqlParameterSource("venueId", venueId).addValue("now", Timestamp.from(Instant.now()));

        Map<String, Long> byStatus = counts("""
                select status, count(*) from submission
                where venue_id = :venueId and status <> 'DRAFT' group by status order by status""", p);
        List<NamedCountDto> byTrack = jdbc.query("""
                select coalesce(t.name, '(no track)') as name, count(*) as n
                from submission s left join track t on t.id = s.track_id
                where s.venue_id = :venueId and s.status <> 'DRAFT'
                group by 1 order by 1""", p, (rs, i) -> new NamedCountDto(rs.getString(1), rs.getLong(2)));
        Map<String, Long> decisions = counts("""
                select d.outcome, count(*) from decision d join submission s on s.id = d.submission_id
                where s.venue_id = :venueId and d.released_at is not null group by d.outcome order by d.outcome""", p);
        long accepted = byStatus.getOrDefault("ACCEPTED", 0L);
        long rejected = byStatus.getOrDefault("REJECTED", 0L);
        Double acceptanceRate = accepted + rejected == 0 ? null : (double) accepted / (accepted + rejected);
        Double daysToDecision = jdbc.queryForObject("""
                select percentile_cont(0.5) within group (order by extract(epoch from first_decision - submitted_at) / 86400)
                from (select s.submitted_at, min(d.released_at) as first_decision
                      from submission s join decision d on d.submission_id = s.id
                      where s.venue_id = :venueId and d.released_at is not null
                      group by s.id, s.submitted_at) x""", p, Double.class);

        var inv = jdbc.queryForMap("""
                select count(*) as total,
                       count(*) filter (where a.status in ('ACCEPTED', 'SUBMITTED')) as accepted,
                       count(*) filter (where a.status = 'DECLINED') as declined,
                       count(*) filter (where a.status = 'SUBMITTED') as submitted,
                       count(*) filter (where a.status in ('INVITED', 'ACCEPTED') and a.due_at < :now
                                        and r.closed_at is null) as overdue
                from review_assignment a
                join review_round r on r.id = a.round_id
                join submission s on s.id = r.submission_id
                where s.venue_id = :venueId""", p);
        Double daysToReview = jdbc.queryForObject("""
                select percentile_cont(0.5) within group (order by extract(epoch from rv.submitted_at - a.invited_at) / 86400)
                from review rv
                join review_assignment a on a.id = rv.assignment_id
                join review_round r on r.id = a.round_id
                join submission s on s.id = r.submission_id
                where s.venue_id = :venueId and rv.submitted_at is not null""", p, Double.class);
        long awaitingRelease = jdbc.queryForObject("""
                select count(*) from decision d join submission s on s.id = d.submission_id
                where s.venue_id = :venueId and d.released_at is null""", p, Long.class);
        List<ReviewerLoadRowDto> load = jdbc.query("""
                select u.display_name, u.email,
                       count(*) filter (where a.status in ('INVITED', 'ACCEPTED') and r.closed_at is null) as open,
                       count(*) filter (where a.status = 'SUBMITTED') as completed
                from review_assignment a
                join review_round r on r.id = a.round_id
                join submission s on s.id = r.submission_id
                join app_user u on u.id = a.reviewer_id
                where s.venue_id = :venueId
                group by u.id, u.display_name, u.email
                order by open desc, completed desc, u.display_name
                limit 25""", p, (rs, i) -> new ReviewerLoadRowDto(rs.getString(1), rs.getString(2), rs.getLong(3),
                rs.getLong(4)));

        return new VenueReportDto(venueId, venue.getName(), byStatus, byTrack, decisions, acceptanceRate,
                daysToDecision, number(inv, "total"), number(inv, "accepted"), number(inv, "declined"),
                number(inv, "submitted"), daysToReview, number(inv, "overdue"), awaitingRelease, load);
    }

    @Transactional(readOnly = true)
    public SystemReportDto systemReport() {
        access.requireAdmin();
        var p = new MapSqlParameterSource("since", Timestamp.from(Instant.now().minusSeconds(86_400)));
        var users = jdbc.queryForMap(
                "select count(*) as total, count(*) filter (where enabled) as enabled from app_user", p);
        List<VenueSummaryDto> venueRows = jdbc.query("""
                select v.id, v.name, v.kind,
                       (select count(*) from submission s where s.venue_id = v.id and s.status <> 'DRAFT'),
                       (select count(*) from submission s where s.venue_id = v.id and s.status = 'UNDER_REVIEW'),
                       (select count(*) from decision d join submission s on s.id = d.submission_id
                        where s.venue_id = v.id and d.released_at is null)
                from venue v order by v.name""", p,
                (rs, i) -> new VenueSummaryDto(rs.getLong(1), rs.getString(2), VenueKind.valueOf(rs.getString(3)),
                        rs.getLong(4), rs.getLong(5), rs.getLong(6)));
        var mail = jdbc.queryForMap("""
                select count(*) filter (where sent_at is null and failed_at is null) as pending,
                       count(*) filter (where failed_at is not null) as failed,
                       count(*) filter (where sent_at >= :since) as sent
                from notification""", p);
        List<FailedMailDto> failed = jdbc.query("""
                select id, to_email, subject, attempts, last_error, failed_at from notification
                where failed_at is not null order by failed_at desc limit 50""", p,
                (rs, i) -> new FailedMailDto(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4),
                        rs.getString(5), rs.getTimestamp(6).toInstant()));
        return new SystemReportDto(number(users, "total"), number(users, "enabled"), venueRows,
                new MailQueueDto(number(mail, "pending"), number(mail, "failed"), number(mail, "sent"), failed));
    }

    /** Puts a failed email back in the queue. */
    @Transactional
    public void retryMail(long notificationId) {
        access.requireAdmin();
        var n = notifications.findById(notificationId).orElseThrow(() -> Errors.notFound("Notification"));
        if (n.getFailedAt() == null) {
            throw Errors.conflict("This message has not failed");
        }
        n.retry(Instant.now());
        audit.record(AuditAction.MAIL_RETRIED, null, "NOTIFICATION", notificationId, Map.of("to", n.getToEmail()));
    }

    private Map<String, Long> counts(String sql, MapSqlParameterSource p) {
        Map<String, Long> out = new LinkedHashMap<>();
        jdbc.query(sql, p, rs -> {
            out.put(rs.getString(1), rs.getLong(2));
        });
        return out;
    }

    private static long number(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }
}
