package org.openreferee.submission;

import org.springframework.data.jpa.repository.JpaRepository;

public interface QuarantinedFileRepository extends JpaRepository<QuarantinedFile, Long> {

    boolean existsByOriginalKey(String originalKey);
}
