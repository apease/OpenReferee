package org.openreferee.user;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmailTokenRepository extends JpaRepository<EmailToken, Long> {

    Optional<EmailToken> findByTokenHash(String tokenHash);

    List<EmailToken> findByEmailAndPurposeAndUsedAtIsNull(String email, EmailToken.Purpose purpose);
}
