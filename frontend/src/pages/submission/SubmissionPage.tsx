import { useCallback, useEffect, useState, type FormEvent } from "react";
import { useNavigate, useParams } from "react-router";
import { api, apiUrl, errorMessage, type Schemas } from "../../api/client";
import { BlindNotice } from "../../components/BlindNotice";
import { ConflictsPanel } from "../../components/ConflictsPanel";
import { DecisionList, DecisionPanel } from "../../components/DecisionPanel";
import { ReviewPanel } from "../../components/ReviewPanel";
import { useAuth } from "../../auth";
import { ErrorMessage } from "../../components/ErrorMessage";
import { SubmissionForm } from "../../components/SubmissionForm";
import { VenueName } from "../../components/VenueImage";
import { ANONYMITY_LABELS, STATUS_LABELS, formatBytes, formatDate } from "../../labels";

type Submission = Schemas["SubmissionDto"];

export function SubmissionPage() {
  const submissionId = Number(useParams().submissionId);
  const navigate = useNavigate();
  const { me } = useAuth();
  const [s, setS] = useState<Submission | null>(null);
  const [editing, setEditing] = useState(false);
  const [decisionsKey, setDecisionsKey] = useState(0);
  const [tracks, setTracks] = useState<Schemas["TrackDto"][]>([]);
  const [error, setError] = useState<string | null>(null);
  const path = { params: { path: { submissionId } } };

  const load = useCallback(async () => {
    const { data, error, response } = await api.GET("/api/submissions/{submissionId}", {
      params: { path: { submissionId } },
    });
    if (data) setS(data);
    else setError(errorMessage(error, response));
  }, [submissionId]);

  useEffect(() => {
    void load();
  }, [load]);

  const venueId = s?.venue.id;
  useEffect(() => {
    if (venueId == null) return;
    void api.GET("/api/venues/{venueId}/tracks", { params: { path: { venueId } } }).then(({ data }) => setTracks(data ?? []));
  }, [venueId]);

  async function act(call: Promise<{ data?: Submission; error?: unknown; response: Response }>) {
    setError(null);
    const { data, error, response } = await call;
    if (data) setS(data);
    else setError(errorMessage(error, response));
  }

  if (!s) return error ? <ErrorMessage message={error} /> : <p>Loading...</p>;

  const current = s.versions.find((v) => v.versionNo === s.currentVersion)!;
  const p = s.permissions;

  return (
    <section className="medium">
      <p className="hint">
        <VenueName id={s.venue.id} name={s.venue.name} hasImage={s.venue.hasImage} />
        {s.track && <> &middot; {s.track.name} track</>} &middot; {ANONYMITY_LABELS[s.venue.anonymity]} review &middot;
        submission {s.id}
      </p>
      <h1>{current.title}</h1>
      <p>
        <span className={`status status-${s.status.toLowerCase()}`}>{STATUS_LABELS[s.status]}</span> &middot; version{" "}
        {s.currentVersion} &middot; submitted by {s.submitterName}
      </p>
      <ErrorMessage message={error} />

      {s.status === "REVISION_REQUESTED" && s.permissions.submit && (
        <p className="notice" role="note">
          A revision has been requested. Read the decision below, then edit the details, add your response to the
          reviewers, upload the revised PDF and submit version {s.currentVersion}.
        </p>
      )}

      {editing ? (
        <>
          <h2>Edit details</h2>
          <SubmissionForm
            submitLabel="Save"
            isRevision={current.versionNo > 1}
            tracks={tracks}
            initial={{
              ...current,
              trackId: s.track?.id,
              authors: s.authors.map((a) => ({ ...a, email: a.email ?? undefined })),
            }}
            onSave={async (body) => {
              const { data, error, response } = await api.PUT("/api/submissions/{submissionId}", { ...path, body });
              if (!data) return errorMessage(error, response);
              setS(data);
              setEditing(false);
              return null;
            }}
          />
          <p>
            <button type="button" className="link" onClick={() => setEditing(false)}>
              Cancel
            </button>
          </p>
        </>
      ) : (
        <>
          <h2>Abstract</h2>
          <p className="prewrap">{current.abstractText || <em>None yet.</em>}</p>
          {current.keywords.length > 0 && <p>Keywords: {current.keywords.join(", ")}</p>}
          {current.responseToReviewers && (
            <>
              <h2>Response to the reviewers</h2>
              <p className="prewrap">{current.responseToReviewers}</p>
            </>
          )}
          <h2>Authors</h2>
          <ol>
            {s.authors.map((a, i) => (
              <li key={i}>
                {a.name}
                {a.affiliation && `, ${a.affiliation}`}
                {a.email && ` <${a.email}>`}
                {a.corresponding && " (corresponding)"}
              </li>
            ))}
          </ol>
          {p.editContent && (
            <button type="button" className="secondary" onClick={() => setEditing(true)}>
              Edit details
            </button>
          )}
        </>
      )}

      {p.uploadFile && (
        <>
          <h2>Paper PDF</h2>
          <BlindNotice anonymity={s.venue.anonymity} />
          <UploadForm hasFile={current.fileName != null} onUpload={(file) => act(api.POST("/api/submissions/{submissionId}/file", {
            ...path,
            body: { file: "" },
            bodySerializer: () => {
              const fd = new FormData();
              fd.append("file", file);
              return fd;
            },
          }))} />
        </>
      )}

      <h2>Versions</h2>
      <table>
        <thead>
          <tr>
            <th scope="col">Version</th>
            <th scope="col">File</th>
            <th scope="col">Size</th>
            <th scope="col">Submitted</th>
          </tr>
        </thead>
        <tbody>
          {s.versions.map((v) => (
            <tr key={v.versionNo}>
              <td>{v.versionNo}</td>
              <td>
                {v.fileName ? (
                  <a href={apiUrl(`/api/submissions/${s.id}/versions/${v.versionNo}/file`)}>{v.fileName}</a>
                ) : (
                  "Not uploaded"
                )}
              </td>
              <td>{formatBytes(v.fileSize)}</td>
              <td>{v.submittedAt ? formatDate(v.submittedAt) : "Not yet"}</td>
            </tr>
          ))}
        </tbody>
      </table>

      {(p.uploadFinal || s.finalVersion) && (
        <FinalVersionPanel s={s} onUpload={(part, file) => act(api.POST(
          part === "file" ? "/api/submissions/{submissionId}/final/file" : "/api/submissions/{submissionId}/final/source",
          {
            ...path,
            body: { file: "" },
            bodySerializer: () => {
              const fd = new FormData();
              fd.append("file", file);
              return fd;
            },
          },
        ))} onSubmit={() => {
          if (confirm("Submit the final version? It cannot be changed afterwards.")) {
            void act(api.POST("/api/submissions/{submissionId}/final/submit", path));
          }
        }} />
      )}

      {p.handle && <ReviewPanel submissionId={s.id} status={s.status} onChange={() => void load()} />}

      {p.handle && (
        <DecisionPanel
          submissionId={s.id}
          status={s.status}
          onDecided={() => {
            setDecisionsKey((k) => k + 1);
            void load();
          }}
        />
      )}

      <DecisionList submissionId={s.id} status={s.status} refreshKey={decisionsKey} />

      {(p.handle || s.submitterId === me?.id) && (
        <ConflictsPanel submissionId={s.id} asOwner={s.submitterId === me?.id} />
      )}

      <div className="actions">
        {p.submit && (
          <button
            type="button"
            onClick={() => {
              if (confirm("Submit this version? It cannot be changed afterwards.")) {
                void act(api.POST("/api/submissions/{submissionId}/submit", path));
              }
            }}
          >
            Submit paper
          </button>
        )}
        {p.startScreening && (
          <button type="button" onClick={() => act(api.POST("/api/submissions/{submissionId}/screening", path))}>
            Start screening
          </button>
        )}
        {p.delete && (
          <button
            type="button"
            className="danger"
            onClick={async () => {
              if (!confirm("Delete this draft and its file?")) return;
              const { error, response } = await api.DELETE("/api/submissions/{submissionId}", path);
              if (response.ok) navigate("/submissions");
              else setError(errorMessage(error, response));
            }}
          >
            Delete draft
          </button>
        )}
      </div>
    </section>
  );
}

/** The final version of an accepted paper: its PDF and its LaTeX source archive, both required. */
function FinalVersionPanel({
  s,
  onUpload,
  onSubmit,
}: {
  s: Submission;
  onUpload: (part: "file" | "source", file: File) => Promise<void>;
  onSubmit: () => void;
}) {
  const f = s.finalVersion;
  const editable = s.permissions.uploadFinal;
  return (
    <>
      <h2>Final version</h2>
      {editable && (
        <p className="hint">
          Upload the final PDF and its LaTeX sources as one .zip or .tar.gz archive (.tex, .bib, .sty, .cls and
          figure files; no hidden files, programs or nested archives). Both are required. Every file is
          virus-checked. The sources are kept for the editors and are never compiled on the server.
        </p>
      )}
      <table>
        <tbody>
          <tr>
            <th scope="row">PDF</th>
            <td>
              {f?.fileName ? (
                <a href={apiUrl(`/api/submissions/${s.id}/final/file`)}>{f.fileName}</a>
              ) : (
                "Not uploaded"
              )}
            </td>
            <td>{formatBytes(f?.fileSize ?? null)}</td>
          </tr>
          <tr>
            <th scope="row">LaTeX sources</th>
            <td>
              {f?.sourceName ? (
                <a href={apiUrl(`/api/submissions/${s.id}/final/source`)}>{f.sourceName}</a>
              ) : (
                "Not uploaded"
              )}
            </td>
            <td>
              {formatBytes(f?.sourceSize ?? null)}
              {f?.sourceFiles != null && <> &middot; {f.sourceFiles} files</>}
            </td>
          </tr>
        </tbody>
      </table>
      {f?.submittedAt && <p>Submitted {formatDate(f.submittedAt)}.</p>}
      {editable && (
        <>
          <UploadForm hasFile={f?.fileName != null} onUpload={(file) => onUpload("file", file)} />
          <UploadForm
            hasFile={f?.sourceName != null}
            what="source archive"
            accept=".zip,.tar.gz,.tgz,application/zip,application/gzip"
            onUpload={(file) => onUpload("source", file)}
          />
          <div className="actions">
            <button type="button" disabled={!f?.fileName || !f?.sourceName} onClick={onSubmit}>
              Submit final version
            </button>
            {(!f?.fileName || !f?.sourceName) && (
              <span className="hint">
                {" "}Upload {!f?.fileName && !f?.sourceName ? "the PDF and the source archive" : !f?.fileName ? "the PDF" : "the source archive"} to submit.
              </span>
            )}
          </div>
        </>
      )}
    </>
  );
}

function UploadForm({
  hasFile,
  onUpload,
  what = "PDF",
  accept = "application/pdf,.pdf",
}: {
  hasFile: boolean;
  onUpload: (file: File) => Promise<void>;
  what?: string;
  accept?: string;
}) {
  const [file, setFile] = useState<File | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!file) return;
    setBusy(true);
    await onUpload(file);
    setBusy(false);
    setFile(null);
    (e.target as HTMLFormElement).reset();
  }

  return (
    <form onSubmit={submit} className="inline">
      <label>
        {hasFile ? `Replace the ${what}` : `Upload the ${what}`} <span className="hint">(up to 50 MB)</span>
        <input type="file" accept={accept} required onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
      </label>
      <button type="submit" disabled={busy || !file}>
        {busy ? "Uploading and scanning..." : "Upload"}
      </button>
    </form>
  );
}
