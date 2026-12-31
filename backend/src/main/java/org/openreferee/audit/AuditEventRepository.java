package org.openreferee.audit;

import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AuditEventRepository
        extends JpaRepository<AuditEvent, Long>, JpaSpecificationExecutor<AuditEvent> {

    long countByActionAndActorEmailAndOccurredAtAfter(AuditAction action, String actorEmail, Instant after);

    long countByActionAndIpAddressAndOccurredAtAfter(AuditAction action, String ipAddress, Instant after);
}
