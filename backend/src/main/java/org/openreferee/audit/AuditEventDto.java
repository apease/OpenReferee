package org.openreferee.audit;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;

public record AuditEventDto(
        long id,
        Instant occurredAt,
        @Schema(nullable = true) Long actorId,
        @Schema(nullable = true) String actorEmail,
        AuditAction action,
        @Schema(nullable = true) Long venueId,
        @Schema(nullable = true) String targetType,
        @Schema(nullable = true) Long targetId,
        boolean adminOverride,
        Map<String, Object> details,
        @Schema(nullable = true) String ipAddress) {}
