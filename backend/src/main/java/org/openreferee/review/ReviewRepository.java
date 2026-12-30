package org.openreferee.review;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    Optional<Review> findByAssignmentId(long assignmentId);

    List<Review> findByAssignmentIdIn(Collection<Long> assignmentIds);
}
