package org.openreferee.notification;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** Locks the next batch of mail due for sending, skipping rows another instance is sending. */
    @Query(value = """
            select * from notification
            where sent_at is null and failed_at is null and next_attempt_at <= :now
            order by id
            limit :limit
            for update skip locked
            """, nativeQuery = true)
    List<Notification> lockDue(@Param("now") Instant now, @Param("limit") int limit);

    Page<Notification> findByUserIdOrderByCreatedAtDesc(long userId, Pageable pageable);

    long countByUserIdAndReadAtIsNull(long userId);

    @Modifying
    @Query("update Notification n set n.readAt = :now where n.userId = :userId and n.readAt is null")
    int markAllRead(@Param("userId") long userId, @Param("now") Instant now);
}
