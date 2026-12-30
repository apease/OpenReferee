package org.openreferee.audit;

import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.openreferee.common.PageResponse;
import org.openreferee.common.Paging;
import org.openreferee.security.AccessService;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read access to the audit log, for administrators only. */
@RestController
@RequestMapping("/api/admin/audit")
public class AuditController {

    private final AuditEventRepository events;
    private final AuditService audit;
    private final AccessService access;

    public AuditController(AuditEventRepository events, AuditService audit, AccessService access) {
        this.events = events;
        this.audit = audit;
        this.access = access;
    }

    @GetMapping
    public PageResponse<AuditEventDto> listAuditEvents(
            @RequestParam(required = false) AuditAction action,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) Long venueId,
            @RequestParam(required = false) Boolean adminOverride,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        access.requireAdmin();
        Specification<AuditEvent> spec = (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            if (action != null) where.add(cb.equal(root.get("action"), action));
            if (actorId != null) where.add(cb.equal(root.get("actorId"), actorId));
            if (venueId != null) where.add(cb.equal(root.get("venueId"), venueId));
            if (adminOverride != null) where.add(cb.equal(root.get("adminOverride"), adminOverride));
            if (from != null) where.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), from));
            if (to != null) where.add(cb.lessThan(root.get("occurredAt"), to));
            return cb.and(where.toArray(Predicate[]::new));
        };
        Sort newestFirst = Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id"));
        return PageResponse.of(events.findAll(spec, Paging.of(page, size, newestFirst)), audit::toDto);
    }
}
