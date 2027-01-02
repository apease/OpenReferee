package org.openreferee.submission;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.openreferee.audit.AuditAction;
import org.openreferee.audit.AuditService;
import org.openreferee.common.Errors;
import org.openreferee.common.OpenRefereeProperties;
import org.openreferee.file.FileStorage;
import org.openreferee.notification.NotificationKind;
import org.openreferee.notification.NotificationService;
import org.openreferee.file.UploadScreening;
import org.openreferee.security.AccessService;
import org.openreferee.security.AppUserPrincipal;
import org.openreferee.submission.SubmissionDtos.AuthorDto;
import org.openreferee.submission.SubmissionDtos.AuthorInput;
import org.openreferee.submission.SubmissionDtos.FinalVersionDto;
import org.openreferee.submission.SubmissionDtos.PaperVersionDto;
import org.openreferee.submission.SubmissionDtos.SubmissionDto;
import org.openreferee.submission.SubmissionDtos.SubmissionPermissionsDto;
import org.openreferee.submission.SubmissionDtos.SubmissionRequest;
import org.openreferee.submission.SubmissionDtos.SubmissionSummaryDto;
import org.openreferee.user.AppUser;
import org.openreferee.user.AppUserRepository;
import org.openreferee.venue.Track;
import org.openreferee.venue.TrackDtos.TrackDto;
import org.openreferee.venue.TrackRepository;
import org.openreferee.venue.Venue;
import org.openreferee.venue.VenueDto;
import org.openreferee.venue.VenueRepository;
import org.openreferee.venue.VenueRole;
import org.openreferee.venue.VenueService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Drafting, uploading and submitting papers, and the editor's first handling of them. */
@Service
public class SubmissionService {

    /** Statuses an editor sees in the venue queue. Drafts stay private to the submitter. */
    private static final Collection<SubmissionStatus> EDITOR_VISIBLE =
            EnumSet.complementOf(EnumSet.of(SubmissionStatus.DRAFT));

    private final SubmissionRepository submissions;
    private final PaperVersionRepository versions;
    private final AuthorRepository authors;
    private final VenueRepository venues;
    private final VenueService venueService;
    private final AppUserRepository users;
    private final SubmissionAccess submissionAccess;
    private final AccessService access;
    private final AuditService audit;
    private final FileStorage storage;
    private final UploadScreening screening;
    private final QuarantineService quarantine;
    private final FinalVersionRepository finals;
    private final OpenRefereeProperties properties;
    private final NotificationService notifications;
    private final TrackRepository tracks;

    public SubmissionService(
            SubmissionRepository submissions,
            PaperVersionRepository versions,
            AuthorRepository authors,
            VenueRepository venues,
            VenueService venueService,
            AppUserRepository users,
            SubmissionAccess submissionAccess,
            AccessService access,
            AuditService audit,
            FileStorage storage,
            UploadScreening screening,
            QuarantineService quarantine,
            FinalVersionRepository finals,
            OpenRefereeProperties properties,
            NotificationService notifications,
            TrackRepository tracks) {
        this.submissions = submissions;
        this.versions = versions;
        this.authors = authors;
        this.venues = venues;
        this.venueService = venueService;
        this.users = users;
        this.submissionAccess = submissionAccess;
        this.access = access;
        this.audit = audit;
        this.storage = storage;
        this.screening = screening;
        this.quarantine = quarantine;
        this.finals = finals;
        this.properties = properties;
        this.notifications = notifications;
        this.tracks = tracks;
    }

    public Submission get(long submissionId) {
        return submissions.findById(submissionId).orElseThrow(() -> Errors.notFound("Submission"));
    }

    public PaperVersion currentVersion(Submission s) {
        return version(s, s.getCurrentVersion());
    }

    public PaperVersion version(Submission s, int versionNo) {
        return versions.findBySubmissionIdAndVersionNo(s.getId(), versionNo)
                .orElseThrow(() -> Errors.notFound("Paper version"));
    }

    /** Starts a draft in a venue that is accepting submissions. */
    @Transactional
    public Submission create(long venueId, SubmissionRequest req) {
        AppUserPrincipal user = access.currentUser();
        Venue venue = venueService.get(venueId);
        if (!venue.isSubmissionsOpen()) {
            throw Errors.conflict("This venue is not accepting submissions");
        }
        Submission s = new Submission(venueId, user.id());
        s.setTrackId(checkTrack(venueId, req.trackId(), true));
        submissions.save(s);
        PaperVersion v = new PaperVersion(s.getId(), 1);
        v.setContent(req.title(), req.abstractText(), req.keywords());
        versions.save(v);
        replaceAuthors(s.getId(), req.authors());
        venueService.ensureRole(venueId, user.id(), VenueRole.SUBMITTER, null);
        audit.record(AuditAction.SUBMISSION_CREATED, venueId, "SUBMISSION", s.getId(), Map.of());
        return s;
    }

    /**
     * Saves the paper's details. The submitter may do so while the current version is unsubmitted;
     * editors may correct them once the paper is submitted.
     */
    @Transactional
    public Submission update(long submissionId, SubmissionRequest req) {
        Submission s = get(submissionId);
        PaperVersion v = currentVersion(s);
        AppUserPrincipal user = access.currentUser();
        boolean asOwner = submissionAccess.isOwner(s, user) && !v.isSubmitted();
        if (!asOwner) {
            submissionAccess.requireEditor(s, "edit details of");
        }
        boolean trackChanged = !java.util.Objects.equals(req.trackId(), s.getTrackId());
        s.setTrackId(checkTrack(s.getVenueId(), req.trackId(),
                trackChanged && asOwner && s.getStatus() == SubmissionStatus.DRAFT));
        v.setContent(req.title(), req.abstractText(), req.keywords());
        if (req.responseToReviewers() != null) {
            v.setResponseToReviewers(req.responseToReviewers());
        }
        replaceAuthors(s.getId(), req.authors());
        audit.record(AuditAction.SUBMISSION_UPDATED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("version", v.getVersionNo(), "by", asOwner ? "submitter" : "editor"));
        return s;
    }

    /**
     * Attaches the PDF to the current, unsubmitted version, replacing any earlier upload. The file
     * must be a PDF within the size limit and pass the security checks ({@link UploadScreening}).
     * A file that looks malicious is quarantined and the editors are alerted.
     */
    @Transactional
    public Submission uploadFile(long submissionId, MultipartFile file) throws IOException {
        Submission s = get(submissionId);
        AppUserPrincipal user = submissionAccess.requireOwner(s);
        PaperVersion v = currentVersion(s);
        if (v.isSubmitted()) {
            throw Errors.conflict("This version has been submitted and its file cannot be changed");
        }
        String name = PdfFiles.cleanFileName(file.getOriginalFilename());
        byte[] content = checkedPdf(s, file, name, QuarantinedFile.Kind.PAPER, user);
        String sha256 = PdfFiles.sha256(content);
        String key = "submissions/%d/v%d/%s.pdf".formatted(s.getId(), v.getVersionNo(), UUID.randomUUID());
        storage.put(key, new ByteArrayInputStream(content), content.length, "application/pdf");
        String previous = v.getFileKey();
        v.setFile(key, name, content.length, sha256);
        versions.flush();
        if (previous != null) {
            storage.delete(previous);
        }
        audit.record(AuditAction.FILE_UPLOADED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("version", v.getVersionNo(), "sha256", sha256, "size", content.length));
        return s;
    }

    /**
     * Reads an uploaded PDF and screens it, returning its content only if it is clean. Rejected
     * files are refused with the reason; suspicious ones are quarantined first.
     */
    byte[] checkedPdf(Submission s, MultipartFile file, String name, QuarantinedFile.Kind kind,
            AppUserPrincipal user) throws IOException {
        if (file.isEmpty()) {
            throw Errors.badRequest("The file is empty");
        }
        if (file.getSize() > properties.uploads().maxSize().toBytes()) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "The file is larger than the limit");
        }
        byte[] content = file.getBytes();
        UploadScreening.Verdict verdict;
        try {
            verdict = screening.screenPdf(content);
        } catch (IOException e) {
            throw scannerUnavailable(e);
        }
        return passOrQuarantine(s, verdict, content, name, kind, user, HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    /** Returns the content if the verdict is clean; otherwise refuses it, quarantining it if suspicious. */
    byte[] passOrQuarantine(Submission s, UploadScreening.Verdict verdict, byte[] content, String name,
            QuarantinedFile.Kind kind, AppUserPrincipal user, HttpStatus rejectedStatus) throws IOException {
        switch (verdict.outcome()) {
            case CLEAN -> {
                return content;
            }
            case REJECTED -> throw new ResponseStatusException(rejectedStatus, verdict.reason());
            default -> {
                AppUser uploader = users.findById(user.id()).orElseThrow();
                quarantine.quarantineUpload(s, kind, content, name, verdict.reason(), uploader);
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                        "The file failed the security checks and has been quarantined for the editors to review ("
                                + verdict.reason() + "). Please upload a clean file.");
            }
        }
    }

    static ResponseStatusException scannerUnavailable(IOException e) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "The virus scanner is unavailable; please try again later", e);
    }

    /**
     * Opens a stored file for download after rescanning it with the virus scanner's current
     * signatures. A file that now fails is quarantined and refused; if the scanner is unavailable
     * nothing is served.
     */
    InputStream openChecked(Submission s, QuarantinedFile.Kind kind, String key, String name, long size,
            String sha256) {
        if (quarantine.isQuarantined(key)) {
            throw Errors.conflict("This file has been quarantined and cannot be downloaded");
        }
        UploadScreening.Verdict verdict;
        try (InputStream in = storage.get(key)) {
            verdict = screening.rescan(in);
        } catch (IOException e) {
            throw scannerUnavailable(e);
        }
        if (!verdict.clean()) {
            quarantine.quarantineStored(s, kind, key, name, size, sha256, verdict.reason());
            throw Errors.conflict("This file failed a virus scan and has been quarantined; the editors have been told");
        }
        return storage.get(key);
    }

    /** Sends the current version to the editors. It can never be changed afterwards. */
    @Transactional
    public Submission submit(long submissionId) {
        Submission s = get(submissionId);
        submissionAccess.requireOwner(s);
        PaperVersion v = currentVersion(s);
        if (v.isSubmitted()) {
            throw Errors.conflict("This version has already been submitted");
        }
        boolean firstVersion = s.getStatus() == SubmissionStatus.DRAFT;
        if (firstVersion && !venueService.get(s.getVenueId()).isSubmissionsOpen()) {
            throw Errors.conflict("This venue is not accepting submissions");
        }
        if (firstVersion) {
            checkTrack(s.getVenueId(), s.getTrackId(), true);
        }
        List<Author> byline = authors.findBySubmissionIdOrderByPositionAsc(s.getId());
        if (v.getAbstractText().isBlank()) throw Errors.badRequest("An abstract is required");
        if (byline.isEmpty()) throw Errors.badRequest("At least one author is required");
        if (byline.stream().noneMatch(a -> a.isCorresponding() && a.getEmail() != null)) {
            throw Errors.badRequest("A corresponding author with an email address is required");
        }
        if (!v.hasFile()) throw Errors.badRequest("The paper's PDF has not been uploaded");
        Instant now = Instant.now();
        v.markSubmitted(now);
        s.setStatus(SubmissionStatus.SUBMITTED);
        if (s.getSubmittedAt() == null) {
            s.setSubmittedAt(now);
        }
        audit.record(AuditAction.SUBMISSION_SUBMITTED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("version", v.getVersionNo(), "sha256", v.getFileSha256()));
        notifySubmitted(s, v);
        return s;
    }

    private void notifySubmitted(Submission s, PaperVersion v) {
        boolean revision = v.getVersionNo() > 1;
        String venue = venueService.get(s.getVenueId()).getName();
        String path = "/submissions/" + s.getId();
        AppUser submitter = users.findById(s.getSubmitterId()).orElseThrow();
        notifications.notify(submitter,
                revision ? NotificationKind.REVISION_RECEIVED : NotificationKind.SUBMISSION_RECEIVED,
                (revision ? "Revision received: " : "Submission received: ") + v.getTitle(),
                """
                %s has received %s of "%s" (submission %d). You can follow its progress in OpenReferee."""
                        .formatted(venue, revision ? "version " + v.getVersionNo() : "your submission", v.getTitle(),
                                s.getId()),
                path);
        for (AppUser editor : submissionAccess.handlingEditors(s)) {
            notifications.notify(editor, NotificationKind.NEW_SUBMISSION,
                    (revision ? "Revised paper to handle: " : "New submission to handle: ") + v.getTitle(),
                    """
                    %s has a %s: "%s" (submission %d, version %d)."""
                            .formatted(venue, revision ? "revised paper" : "new submission", v.getTitle(), s.getId(),
                                    v.getVersionNo()),
                    path);
        }
    }

    /** Deletes a draft that was never submitted, with its uploaded file. */
    @Transactional
    public void deleteDraft(long submissionId) {
        Submission s = get(submissionId);
        submissionAccess.requireOwner(s);
        if (s.getStatus() != SubmissionStatus.DRAFT) {
            throw Errors.conflict("Only drafts can be deleted");
        }
        List<String> keys = versions.findBySubmissionIdOrderByVersionNoAsc(s.getId()).stream()
                .map(PaperVersion::getFileKey)
                .filter(k -> k != null)
                .toList();
        submissions.delete(s);
        submissions.flush();
        keys.forEach(storage::delete);
        audit.record(AuditAction.SUBMISSION_DELETED, s.getVenueId(), "SUBMISSION", s.getId(), Map.of());
    }

    /** An editor takes a newly submitted paper into screening. */
    @Transactional
    public Submission startScreening(long submissionId) {
        Submission s = get(submissionId);
        submissionAccess.requireEditor(s, "screen");
        if (s.getStatus() != SubmissionStatus.SUBMITTED) {
            throw Errors.conflict("Only newly submitted papers can be taken into screening");
        }
        changeStatus(s, SubmissionStatus.SCREENING);
        return s;
    }

    /** Moves a submission to a new status and records the change. */
    @Transactional
    public void changeStatus(Submission s, SubmissionStatus to) {
        SubmissionStatus from = s.getStatus();
        s.setStatus(to);
        audit.record(AuditAction.SUBMISSION_STATUS_CHANGED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("from", from, "to", to));
    }

    /** Opens a version's PDF for the submitter, an editor, or a reviewer who accepted the round. */
    @Transactional
    public InputStream openFile(long submissionId, int versionNo) {
        Submission s = get(submissionId);
        submissionAccess.requireFileAccess(s, versionNo);
        PaperVersion v = version(s, versionNo);
        if (!v.hasFile()) {
            throw Errors.notFound("File");
        }
        InputStream in = openChecked(s, QuarantinedFile.Kind.PAPER, v.getFileKey(), v.getFileName(),
                v.getFileSize(), v.getFileSha256());
        audit.record(AuditAction.FILE_DOWNLOADED, s.getVenueId(), "SUBMISSION", s.getId(),
                Map.of("version", versionNo));
        return in;
    }

    @Transactional
    public SubmissionDto view(long submissionId) {
        Submission s = get(submissionId);
        submissionAccess.requireViewer(s, "view");
        return toDto(s);
    }

    @Transactional(readOnly = true)
    public List<SubmissionSummaryDto> mine() {
        return summaries(submissions.findBySubmitterIdOrderByCreatedAtDesc(access.currentUser().id()));
    }

    /** The venue's submissions as its editors see them, leaving out drafts and the editor's own papers. */
    @Transactional(readOnly = true)
    public List<SubmissionSummaryDto> forVenue(long venueId, SubmissionStatus status, Long trackId) {
        venueService.get(venueId);
        AppUserPrincipal user = access.currentUser();
        if (!user.systemAdmin() && !access.hasVenueRole(user.id(), venueId, VenueRole.EDITOR)) {
            throw new org.springframework.security.access.AccessDeniedException("Not permitted in this venue");
        }
        Collection<SubmissionStatus> statuses = status == null ? EDITOR_VISIBLE
                : EDITOR_VISIBLE.contains(status) ? List.of(status) : List.of();
        List<Submission> list = submissions.findByVenueIdAndStatusInOrderBySubmittedAtDesc(venueId, statuses)
                .stream()
                .filter(s -> trackId == null || trackId.equals(s.getTrackId()))
                .filter(s -> !submissionAccess.hasConflict(s, user))
                .toList();
        return summaries(list);
    }

    /**
     * Validates a submission's track. A venue with tracks requires one; a venue without allows none.
     *
     * @param enforceDeadline whether a track whose deadline has passed is refused
     * @return the track id to store
     */
    private Long checkTrack(long venueId, Long trackId, boolean enforceDeadline) {
        if (trackId == null) {
            if (tracks.existsByVenueId(venueId)) {
                throw Errors.badRequest("Choose a track for this submission");
            }
            return null;
        }
        Track track = tracks.findById(trackId)
                .filter(t -> t.getVenueId() == venueId)
                .orElseThrow(() -> Errors.badRequest("This track does not belong to the venue"));
        if (enforceDeadline && track.isClosed(Instant.now())) {
            throw Errors.conflict("The submission deadline for the " + track.getName() + " track has passed");
        }
        return trackId;
    }

    private void replaceAuthors(long submissionId, List<AuthorInput> inputs) {
        authors.deleteBySubmissionId(submissionId);
        for (int i = 0; i < inputs.size(); i++) {
            AuthorInput a = inputs.get(i);
            authors.save(new Author(submissionId, i + 1, a.name(), a.email(), a.affiliation(),
                    Boolean.TRUE.equals(a.corresponding())));
        }
    }

    private SubmissionDto toDto(Submission s) {
        AppUserPrincipal user = access.currentUser();
        Venue venue = venueService.get(s.getVenueId());
        AppUser submitter = users.findById(s.getSubmitterId()).orElseThrow();
        List<PaperVersion> all = versions.findBySubmissionIdOrderByVersionNoAsc(s.getId());
        PaperVersion current = all.stream()
                .filter(v -> v.getVersionNo() == s.getCurrentVersion())
                .findFirst()
                .orElseThrow();
        boolean owner = submissionAccess.isOwner(s, user);
        boolean ownerCanEdit = owner && !current.isSubmitted();
        boolean editor = submissionAccess.mayEdit(s, user);
        FinalVersion finalVersion = finals.findById(s.getId()).orElse(null);
        var permissions = new SubmissionPermissionsDto(
                ownerCanEdit || editor,
                ownerCanEdit,
                ownerCanEdit,
                owner && s.getStatus() == SubmissionStatus.DRAFT,
                editor && s.getStatus() == SubmissionStatus.SUBMITTED,
                editor,
                owner && s.getStatus() == SubmissionStatus.ACCEPTED
                        && (finalVersion == null || !finalVersion.isSubmitted()));
        return new SubmissionDto(
                s.getId(),
                VenueDto.of(venue),
                s.getTrackId() == null ? null : tracks.findById(s.getTrackId()).map(TrackDto::of).orElse(null),
                s.getStatus(),
                s.getCurrentVersion(),
                submitter.getId(),
                submitter.getDisplayName(),
                submitter.getEmail(),
                s.getCreatedAt(),
                s.getSubmittedAt(),
                authors.findBySubmissionIdOrderByPositionAsc(s.getId()).stream().map(AuthorDto::of).toList(),
                all.stream().map(PaperVersionDto::of).toList(),
                finalVersion == null ? null : FinalVersionDto.of(finalVersion),
                permissions);
    }

    private List<SubmissionSummaryDto> summaries(List<Submission> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        List<Long> ids = list.stream().map(Submission::getId).toList();
        Map<Long, PaperVersion> current = versions.findBySubmissionIdIn(ids).stream()
                .filter(v -> list.stream().anyMatch(
                        s -> s.getId().equals(v.getSubmissionId()) && s.getCurrentVersion() == v.getVersionNo()))
                .collect(Collectors.toMap(PaperVersion::getSubmissionId, Function.identity()));
        Map<Long, List<String>> names = authors.findBySubmissionIdIn(ids).stream()
                .sorted(java.util.Comparator.comparingInt(Author::getPosition))
                .collect(Collectors.groupingBy(Author::getSubmissionId,
                        Collectors.mapping(Author::getName, Collectors.toList())));
        Map<Long, Venue> venueById = venues.findAllById(list.stream().map(Submission::getVenueId).toList()).stream()
                .collect(Collectors.toMap(Venue::getId, Function.identity()));
        Map<Long, String> trackNames = tracks.findAllById(
                        list.stream().map(Submission::getTrackId).filter(java.util.Objects::nonNull).toList())
                .stream()
                .collect(Collectors.toMap(Track::getId, Track::getName));
        Map<Long, AppUser> submitterById = users.findAllById(list.stream().map(Submission::getSubmitterId).toList())
                .stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
        return list.stream()
                .map(s -> new SubmissionSummaryDto(
                        s.getId(),
                        s.getVenueId(),
                        venueById.get(s.getVenueId()).getName(),
                        s.getTrackId(),
                        s.getTrackId() == null ? null : trackNames.get(s.getTrackId()),
                        current.get(s.getId()).getTitle(),
                        s.getStatus(),
                        s.getCurrentVersion(),
                        submitterById.get(s.getSubmitterId()).getDisplayName(),
                        names.getOrDefault(s.getId(), List.of()),
                        s.getCreatedAt(),
                        s.getSubmittedAt()))
                .toList();
    }
}
