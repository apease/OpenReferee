package org.openreferee.submission;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuthorRepository extends JpaRepository<Author, Long> {

    List<Author> findBySubmissionIdOrderByPositionAsc(long submissionId);

    boolean existsBySubmissionIdAndEmail(long submissionId, String email);

    List<Author> findBySubmissionIdIn(Collection<Long> submissionIds);

    @Modifying
    @Query("delete from Author a where a.submissionId = :submissionId")
    void deleteBySubmissionId(@Param("submissionId") long submissionId);
}
