package org.openreferee.submission;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.file.FileStorage;
import org.openreferee.notification.NotificationKind;
import org.openreferee.notification.NotificationService;
import org.openreferee.user.AppUser;
import org.openreferee.user.AppUserRepository;
import org.openreferee.venue.VenueService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quarantines files that failed the security checks and alerts the paper's editors, with who
 * uploaded the file, when, from where, and its hash. Each record is written in its own
 * transaction, so it survives the rejection of the request that triggered it.
 */
@Service
public class QuarantineService {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'")
            .withZone(ZoneOffset.UTC);

    private final QuarantinedFileRepository quarantined;
    private final FileStorage storage;
    private final SubmissionAccess submissionAccess;
    private final AppUserRepository users;
    private final NotificationService notifications;
    private final VenueService venues;
    private final AuditService audit;

    public QuarantineService(
            QuarantinedFileRepository quarantined,
            FileStorage storage,
            SubmissionAccess submissionAccess,
            AppUserRepository users,
            NotificationService notifications,
            VenueService venues,
            AuditService audit) {
        this.quarantined = quarantined;
        this.storage = storage;
        this.submissionAccess = submissionAccess;
        this.users = users;
        this.notifications = notifications;
        this.venues = venues;
        this.audit = audit;
    }

    /** True if the stored file at this key was quarantined on a later rescan and must not be served. */
    public boolean isQuarantined(String key) {
        return quarantined.existsByOriginalKey(key);
    }

    /**
     * Keeps a rejected upload under the quarantine prefix, records it and alerts the editors.
     *
     * @param uploader the user who uploaded it
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public QuarantinedFile quarantineUpload(Submission s, QuarantinedFile.Kind kind, byte[] content, String fileName,
            String reason, AppUser uploader) throws IOException {
        String key = quarantineKey(s);
        storage.put(key, new ByteArrayInputStream(content), content.length, "application/octet-stream");
        return record(new QuarantinedFile(s, uploader.getId(), uploader.getEmail(), AuditService.clientAddress(), kind,
                fileName, content.length, PdfFiles.sha256(content), reason, key, null), s, uploader);
    }

    /**
     * Quarantines a file already in storage that failed a rescan. Submitted files cannot be
     * removed, so a copy goes to quarantine and {@link #isQuarantined} blocks the original.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public QuarantinedFile quarantineStored(Submission s, QuarantinedFile.Kind kind, String key, String fileName,
            long size, String sha256, String reason) {
        String copy = quarantineKey(s);
        storage.copyToQuarantine(key, copy);
        AppUser uploader = users.findById(s.getSubmitterId()).orElseThrow();
        return record(new QuarantinedFile(s, uploader.getId(), uploader.getEmail(), null, kind, fileName, size,
                sha256, reason + " (found when rescanned before download)", copy, key), s, uploader);
    }

    private static String quarantineKey(Submission s) {
        return FileStorage.QUARANTINE + "submissions/%d/%s.bin".formatted(s.getId(), UUID.randomUUID());
    }

    private QuarantinedFile record(QuarantinedFile q, Submission s, AppUser uploader) {
        quarantined.save(q);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("quarantinedFile", q.getId());
        details.put("kind", q.kind().name());
        details.put("sha256", q.sha256());
        details.put("reason", q.reason());
        details.put("uploader", uploader.getId());
        audit.recordIndependently(uploader.getId(), uploader.getEmail(), AuditAction.FILE_QUARANTINED, s.getVenueId(),
                "SUBMISSION", s.getId(), false, details);
        alert(q, s, uploader);
        return q;
    }

    private void alert(QuarantinedFile q, Submission s, AppUser uploader) {
        String subject = "Quarantined upload on submission " + s.getId();
        String body = """
                A file uploaded to %s failed the security checks and has been quarantined. Nobody can \
                download it through OpenReferee.

                Submission:  %d
                File:        %s (%s, %d bytes)
                SHA-256:     %s
                Reason:      %s
                Uploaded by: %s <%s> (user %d)
                Time:        %s
                Address:     %s

                The file is kept under %s in the storage area for inspection by an administrator."""
                .formatted(venues.get(s.getVenueId()).getName(), s.getId(), q.fileName(), kindLabel(q.kind()),
                        q.size(), q.sha256(), q.reason(), uploader.getDisplayName(), uploader.getEmail(),
                        uploader.getId(), WHEN.format(q.getQuarantinedAt()),
                        q.ipAddress() == null ? "unknown" : q.ipAddress(), q.getStorageKey());
        String path = s.getStatus() == SubmissionStatus.DRAFT ? null : "/submissions/" + s.getId();
        List<AppUser> editors = submissionAccess.handlingEditors(s);
        if (editors.isEmpty()) {
            notifications.notifyAdmins(NotificationKind.FILE_QUARANTINED, subject, body, path);
        } else {
            editors.forEach(editor -> notifications.notify(editor, NotificationKind.FILE_QUARANTINED, subject, body,
                    path));
        }
    }

    private static String kindLabel(QuarantinedFile.Kind kind) {
        return switch (kind) {
            case PAPER -> "paper PDF";
            case FINAL_PAPER -> "final-version PDF";
            case SOURCE -> "LaTeX source archive";
        };
    }
}
