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

    /** True if the reviewer accepted (or completed) a review of this paper version. */
    default boolean hasAcceptedForVersion(long submissionId, int versionNo, long reviewerId) {
        return existsForVersion(submissionId, versionNo, reviewerId,
                EnumSet.of(AssignmentStatus.ACCEPTED, AssignmentStatus.SUBMITTED));
    }
}
