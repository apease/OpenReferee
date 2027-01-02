package org.openreferee.submission;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.common.Errors;
import org.openreferee.common.OpenRefereeProperties;
import org.openreferee.file.FileStorage;
import org.openreferee.file.SourceArchives;
import org.openreferee.file.UploadScreening;
import org.openreferee.notification.NotificationKind;
import org.openreferee.notification.NotificationService;
import org.openreferee.security.AppUserPrincipal;
import org.openreferee.user.AppUser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * The final version of an accepted paper. Once the acceptance is released, the submitter uploads
 * the final PDF and the LaTeX sources as one .zip or .tar.gz archive, then submits them; both are
 * required. Both pass the same security checks as any paper, and the archive is checked and
 * scanned entry by entry. The server never unpacks the archive to disk or compiles it.
 */
@Service
public class FinalVersionService {

    private final FinalVersionRepository finals;
    private final SubmissionService submissions;
    private final SubmissionAccess submissionAccess;
    private final UploadScreening screening;
    private final FileStorage storage;
    private final AuditService audit;
    private final NotificationService notifications;
    private final OpenRefereeProperties properties;

    public FinalVersionService(
            FinalVersionRepository finals,
            SubmissionService submissions,
            SubmissionAccess submissionAccess,
            UploadScreening screening,
            FileStorage storage,
            AuditService audit,
            NotificationService notifications,
            OpenRefereeProperties properties) {
        this.finals = finals;
        this.submissions = submissions;
        this.submissionAccess = submissionAccess;
        this.screening = screening;
        this.storage = storage;
        this.audit = audit;
        this.notifications = notifications;
        this.properties = properties;
    }

    /** Attaches the final PDF, replacing any earlier one. */
    @Transactional
    public void uploadFile(long submissionId, MultipartFile file) throws IOException {
        Submission s = submissions.get(submissionId);
        AppUserPrincipal user = requireEditable(s);
        FinalVersion f = finals.findById(s.getId()).orElseGet(() -> finals.save(new FinalVersion(s.getId())));
        String name = PdfFiles.cleanFileName(file.getOriginalFilename());
        byte[] content = submissions.checkedPdf(s, file, name, QuarantinedFile.Kind.FINAL_PAPER, user);
        String sha256 = PdfFiles.sha256(content);
        String key = "submissions/%d/final/%s.pdf".formatted(s.getId(), UUID.randomUUID());
        storage.put(key, new ByteArrayInputStream(content), content.length, "application/pdf");
        String previous = f.getFileKey();
        f.setFile(key, name, content.length, sha256);
        finals.flush();
        if (previous != null) {
            storage.delete(previous);
        }
        audit.record(AuditAction.FINAL_VERSION_UPLOADED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("file", "pdf", "sha256", sha256, "size", content.length));
    }

    /** Attaches the LaTeX source archive, replacing any earlier one. */
    @Transactional
    public void uploadSource(long submissionId, MultipartFile file) throws IOException {
        Submission s = submissions.get(submissionId);
        AppUserPrincipal user = requireEditable(s);
        FinalVersion f = finals.findById(s.getId()).orElseGet(() -> finals.save(new FinalVersion(s.getId())));
        if (file.isEmpty()) {
            throw Errors.badRequest("The file is empty");
        }
        if (file.getSize() > properties.uploads().sourceMaxSize().toBytes()) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "The archive is larger than the limit");
        }
        byte[] content = file.getBytes();
        String extension = SourceArchives.isGzip(content) ? "tar.gz" : "zip";
        String name = PdfFiles.cleanFileName(file.getOriginalFilename(), "source." + extension);
        UploadScreening.ArchiveVerdict result;
        try {
            result = screening.screenSourceArchive(content);
        } catch (IOException e) {
            throw SubmissionService.scannerUnavailable(e);
        }
        submissions.passOrQuarantine(s, result.verdict(), content, name, QuarantinedFile.Kind.SOURCE, user,
                HttpStatus.UNPROCESSABLE_CONTENT);
        String sha256 = PdfFiles.sha256(content);
        String key = "submissions/%d/final/%s.%s".formatted(s.getId(), UUID.randomUUID(), extension);
        storage.put(key, new ByteArrayInputStream(content), content.length,
                extension.equals("zip") ? "application/zip" : "application/gzip");
        String previous = f.getSourceKey();
        f.setSource(key, name, content.length, sha256, result.files());
        finals.flush();
        if (previous != null) {
            storage.delete(previous);
        }
        audit.record(AuditAction.FINAL_VERSION_UPLOADED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("file", "source", "sha256", sha256, "size", content.length, "entries", result.files()));
    }

    /**
     * Sends the final version to the editors. It needs both the final PDF and the source archive,
     * and both are rescanned first, so a file that fails with current signatures is quarantined
     * and the submission refused. It can never be changed afterwards.
     */
    @Transactional
    public void submit(long submissionId) throws IOException {
        Submission s = submissions.get(submissionId);
        requireEditable(s);
        FinalVersion f = finals.findById(s.getId()).orElse(null);
        if (f == null || !f.hasFile()) {
            throw Errors.badRequest("The final PDF has not been uploaded");
        }
        if (!f.hasSource()) {
            throw Errors.badRequest("The LaTeX source archive has not been uploaded");
        }
        try (InputStream pdf = submissions.openChecked(s, QuarantinedFile.Kind.FINAL_PAPER, f.getFileKey(),
                        f.getFileName(), f.getFileSize(), f.getFileSha256());
                InputStream source = submissions.openChecked(s, QuarantinedFile.Kind.SOURCE, f.getSourceKey(),
                        f.getSourceName(), f.getSourceSize(), f.getSourceSha256())) {
            f.markSubmitted(Instant.now());
        }
        audit.record(AuditAction.FINAL_VERSION_SUBMITTED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("sha256", f.getFileSha256(), "sourceSha256", f.getSourceSha256()));
        String title = submissions.currentVersion(s).getTitle();
        for (AppUser editor : submissionAccess.handlingEditors(s)) {
            notifications.notify(editor, NotificationKind.FINAL_VERSION_RECEIVED, "Final version received: " + title,
                    "The authors of \"%s\" (submission %d) have submitted the final version with its LaTeX sources."
                            .formatted(title, s.getId()),
                    "/submissions/" + s.getId());
        }
    }

    /** Opens the final PDF for the submitter or an editor, after rescanning it. */
    @Transactional
    public InputStream openFile(long submissionId) {
        Submission s = submissions.get(submissionId);
        submissionAccess.requireViewer(s, "download the final version of");
        FinalVersion f = finals.findById(s.getId()).filter(FinalVersion::hasFile)
                .orElseThrow(() -> Errors.notFound("File"));
        InputStream in = submissions.openChecked(s, QuarantinedFile.Kind.FINAL_PAPER, f.getFileKey(),
                f.getFileName(), f.getFileSize(), f.getFileSha256());
        audit.record(AuditAction.FILE_DOWNLOADED, s.getVenueId(), "SUBMISSION", s.getId(), Map.of("file", "final"));
        return in;
    }

    /** Opens the source archive for the submitter or an editor, after rescanning it. */
    @Transactional
    public InputStream openSource(long submissionId) {
        Submission s = submissions.get(submissionId);
        submissionAccess.requireViewer(s, "download the sources of");
        FinalVersion f = finals.findById(s.getId()).filter(FinalVersion::hasSource)
                .orElseThrow(() -> Errors.notFound("File"));
        InputStream in = submissions.openChecked(s, QuarantinedFile.Kind.SOURCE, f.getSourceKey(),
                f.getSourceName(), f.getSourceSize(), f.getSourceSha256());
        audit.record(AuditAction.FILE_DOWNLOADED, s.getVenueId(), "SUBMISSION", s.getId(), Map.of("file", "source"));
        return in;
    }

    /** The file name extension the stored source archive is served under. */
    @Transactional(readOnly = true)
    public String sourceExtension(long submissionId) {
        return finals.findById(submissionId).map(FinalVersion::getSourceKey).filter(k -> k.endsWith(".tar.gz"))
                .map(k -> "tar.gz").orElse("zip");
    }

    private AppUserPrincipal requireEditable(Submission s) {
        AppUserPrincipal user = submissionAccess.requireOwner(s);
        if (s.getStatus() != SubmissionStatus.ACCEPTED) {
            throw Errors.conflict("A final version can be uploaded only once the paper has been accepted");
        }
        if (finals.findById(s.getId()).map(FinalVersion::isSubmitted).orElse(false)) {
            throw Errors.conflict("The final version has been submitted and cannot be changed");
        }
        return user;
    }
}
