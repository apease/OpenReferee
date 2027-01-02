package org.openreferee.user;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByEmail(String email);

    /** The user, locked against concurrent updates for the rest of the transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from AppUser u where u.email = :email")
    Optional<AppUser> lockByEmail(@Param("email") String email);

    boolean existsByEmail(String email);

    boolean existsBySystemAdminTrueAndEnabledTrue();

    boolean existsBySystemAdminTrueAndEnabledTrueAndLockedAtIsNull();

    List<AppUser> findBySystemAdminTrueAndEnabledTrue();

    @Query("""
            select u from AppUser u
            where lower(u.email) like lower(concat('%', :q, '%'))
               or lower(u.displayName) like lower(concat('%', :q, '%'))
            """)
    Page<AppUser> search(@Param("q") String q, Pageable pageable);
}
