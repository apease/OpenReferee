package org.openreferee.review;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReviewAssignmentRepository extends JpaRepository<ReviewAssignment, Long> {

    List<ReviewAssignment> findByRoundIdInOrderByInvitedAtAsc(Collection<Long> roundIds);

    Optional<ReviewAssignment> findByRoundIdAndReviewerId(long roundId, long reviewerId);

    List<ReviewAssignment> findByReviewerIdAndStatusInOrderByDueAtAsc(
            long reviewerId, Collection<AssignmentStatus> statuses);

    @Query("""
            select count(a) > 0 from ReviewAssignment a, ReviewRound r
            where a.roundId = r.id and r.submissionId = :submissionId and r.versionNo = :versionNo
              and a.reviewerId = :reviewerId and a.status in :statuses
            """)
    boolean existsForVersion(
            @Param("submissionId") long submissionId,
            @Param("versionNo") int versionNo,
            @Param("reviewerId") long reviewerId,
            @Param("statuses") Collection<AssignmentStatus> statuses);

    /** Open-round invitations not yet reminded whose deadline falls before the given time. */
    @Query("""
            select a from ReviewAssignment a, ReviewRound r
            where a.roundId = r.id and r.closedAt is null and a.status in :statuses
              and a.reminderSentAt is null and a.dueAt > :now and a.dueAt <= :horizon
            """)
    List<ReviewAssignment> findDueForReminder(
            @Param("now") java.time.Instant now,
            @Param("horizon") java.time.Instant horizon,
            @Param("statuses") Collection<AssignmentStatus> statuses);

    @Query("""
            select a from ReviewAssignment a, ReviewRound r
            where a.roundId = r.id and r.closedAt is null and a.status in :statuses
              and a.overdueNoticeSentAt is null and a.dueAt <= :now
            """)
    List<ReviewAssignment> findNewlyOverdue(
            @Param("now") java.time.Instant now, @Param("statuses") Collection<AssignmentStatus> statuses);

    List<ReviewAssignment> findByRoundIdAndStatusIn(long roundId, Collection<AssignmentStatus> statuses);

    List<ReviewAssignment> findByRoundId(long roundId);

    /** Rows of (reviewer id, count) of the given statuses across the venue's open rounds. */
    @Query("""
            select a.reviewerId, count(a) from ReviewAssignment a, ReviewRound r, Submission s
            where a.roundId = r.id and r.submissionId = s.id and s.venueId = :venueId
              and r.closedAt is null and a.status in :statuses
            group by a.reviewerId
            """)
    List<Object[]> countOpenByReviewer(
            @Param("venueId") long venueId, @Param("statuses") Collection<AssignmentStatus> statuses);

    /** True if the reviewer accepted (or completed) a review of this paper version. */
    default boolean hasAcceptedForVersion(long submissionId, int versionNo, long reviewerId) {
        return existsForVersion(submissionId, versionNo, reviewerId,
                EnumSet.of(AssignmentStatus.ACCEPTED, AssignmentStatus.SUBMITTED));
    }
}
