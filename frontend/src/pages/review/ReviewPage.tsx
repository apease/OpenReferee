import { useCallback, useEffect, useState, type FormEvent } from "react";
import { useParams } from "react-router";
import { api, apiUrl, errorMessage, type Schemas } from "../../api/client";
import { ErrorMessage } from "../../components/ErrorMessage";
import { ReviewView } from "../../components/ReviewView";
import { ANONYMITY_LABELS, ASSIGNMENT_LABELS, RECOMMENDATION_LABELS, formatDay } from "../../labels";

type Assignment = Schemas["ReviewerAssignmentDto"];
type Recommendation = NonNullable<Schemas["ReviewDto"]["recommendation"]>;

/** A reviewer's view of one invitation: the paper, the response, and the review form. */
export function ReviewPage() {
  const assignmentId = Number(useParams().assignmentId);
  const [a, setA] = useState<Assignment | null>(null);
  const [error, setError] = useState<string | null>(null);
  const path = { params: { path: { assignmentId } } };

  const load = useCallback(async () => {
    const { data, error, response } = await api.GET("/api/assignments/{assignmentId}", {
      params: { path: { assignmentId } },
    });
    if (data) setA(data);
    else setError(errorMessage(error, response));
  }, [assignmentId]);

  useEffect(() => {
    void load();
  }, [load]);

  async function act(call: Promise<{ data?: Assignment; error?: unknown; response: Response }>): Promise<boolean> {
    setError(null);
    const { data, error, response } = await call;
    if (data) setA(data);
    else setError(errorMessage(error, response));
    return Boolean(data);
  }

  if (!a) return error ? <ErrorMessage message={error} /> : <p>Loading...</p>;

  return (
    <section className="medium">
      <p className="hint">
        {a.venueName} &middot; {ANONYMITY_LABELS[a.anonymity]} review &middot; round {a.roundNo}
      </p>
      <h1>{a.title}</h1>
      <p>
        <span className="status">{ASSIGNMENT_LABELS[a.status]}</span> &middot;{" "}
        <span className={a.overdue ? "overdue" : undefined}>
          due {formatDay(a.dueAt)}
          {a.overdue && " (overdue)"}
        </span>
      </p>
      <ErrorMessage message={error} />

      <h2>Abstract</h2>
      <p className="prewrap">{a.abstractText}</p>
      {a.keywords.length > 0 && <p>Keywords: {a.keywords.join(", ")}</p>}
      {a.responseToReviewers && (
        <>
          <h2>The authors' response to the previous reviews</h2>
          <p className="prewrap">{a.responseToReviewers}</p>
        </>
      )}
      <h2>Authors</h2>
      {a.authorsHidden ? (
        <p>Withheld: this venue uses double-blind review.</p>
      ) : (
        <ol>
          {a.authors.map((au, i) => (
            <li key={i}>
              {au.name}
              {au.affiliation && `, ${au.affiliation}`}
            </li>
          ))}
        </ol>
      )}
      {a.fileAvailable && (
        <p>
          <a className="button" href={apiUrl(`/api/submissions/${a.submissionId}/versions/${a.versionNo}/file`)}>
            Download the paper (PDF)
          </a>
        </p>
      )}

      {a.canRespond && <RespondForm onAccept={() => act(api.POST("/api/assignments/{assignmentId}/accept", path))} onDecline={(reason, conflict) => act(api.POST("/api/assignments/{assignmentId}/decline", { ...path, body: { reason, conflict } }))} />}

      {a.canEditReview && (
        <ReviewForm
          assignment={a}
          onSave={(body) => act(api.PUT("/api/assignments/{assignmentId}/review", { ...path, body }))}
          onSubmit={() => act(api.POST("/api/assignments/{assignmentId}/review/submit", path))}
        />
      )}

      {a.status === "SUBMITTED" && a.review && (
        <>
          <h2>Your review</h2>
          <ReviewView review={a.review} criteria={a.criteria} headingLevel={3} />
        </>
      )}
    </section>
  );
}

function RespondForm({
  onAccept,
  onDecline,
}: {
  onAccept: () => Promise<boolean>;
  onDecline: (reason: string, conflict: boolean) => Promise<boolean>;
}) {
  const [declining, setDeclining] = useState(false);
  const [reason, setReason] = useState("");
  const [conflict, setConflict] = useState(false);

  return (
    <>
      <h2>Will you review this paper?</h2>
      {!declining ? (
        <div className="actions">
          <button type="button" onClick={() => void onAccept()}>
            Accept
          </button>
          <button type="button" className="secondary" onClick={() => setDeclining(true)}>
            Decline
          </button>
        </div>
      ) : (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            void onDecline(reason, conflict);
          }}
        >
          <label>
            Reason <span className="hint">(optional, seen by the editor)</span>
            <textarea rows={3} value={reason} onChange={(e) => setReason(e.target.value)} />
          </label>
          <label className="check">
            <input type="checkbox" checked={conflict} onChange={(e) => setConflict(e.target.checked)} />I have a conflict
            of interest with this paper
          </label>
          <div className="actions">
            <button type="submit">Decline invitation</button>
            <button type="button" className="link" onClick={() => setDeclining(false)}>
              Back
            </button>
          </div>
        </form>
      )}
    </>
  );
}

function ReviewForm({
  assignment,
  onSave,
  onSubmit,
}: {
  assignment: Assignment;
  onSave: (body: Schemas["ReviewRequest"]) => Promise<boolean>;
  onSubmit: () => Promise<boolean>;
}) {
  const r = assignment.review;
  const [scores, setScores] = useState<Record<string, number>>(r?.scores ?? {});
  const [recommendation, setRecommendation] = useState<Recommendation | "">(r?.recommendation ?? "");
  const [commentsToAuthor, setComments] = useState(r?.commentsToAuthor ?? "");
  const [confidentialComments, setConfidential] = useState(r?.confidentialComments ?? "");
  const [saved, setSaved] = useState(false);

  const body = () => ({
    scores,
    recommendation: recommendation || undefined,
    commentsToAuthor,
    confidentialComments,
  });

  async function save(e: FormEvent) {
    e.preventDefault();
    setSaved(await onSave(body()));
  }

  async function submit() {
    if (!confirm("Submit your review? It cannot be changed afterwards.")) return;
    if (await onSave(body())) await onSubmit();
  }

  return (
    <form onSubmit={save}>
      <h2>Your review</h2>
      <p className="hint">Saved drafts are visible only to you until you submit.</p>
      {assignment.criteria.map((c) => (
        <label key={c.key}>
          {c.label} {c.description && <span className="hint">{c.description}</span>}
          <select
            value={scores[c.key] ?? ""}
            onChange={(e) => {
              const next = { ...scores };
              if (e.target.value === "") delete next[c.key];
              else next[c.key] = Number(e.target.value);
              setScores(next);
              setSaved(false);
            }}
          >
            <option value="">Not scored</option>
            {Array.from({ length: c.max - c.min + 1 }, (_, i) => c.min + i).map((n) => (
              <option key={n} value={n}>
                {n}
                {n === c.min ? " (lowest)" : n === c.max ? " (highest)" : ""}
              </option>
            ))}
          </select>
        </label>
      ))}
      <label>
        Recommendation
        <select value={recommendation} onChange={(e) => setRecommendation(e.target.value as Recommendation | "")}>
          <option value="">Choose...</option>
          {(Object.keys(RECOMMENDATION_LABELS) as Recommendation[]).map((k) => (
            <option key={k} value={k}>
              {RECOMMENDATION_LABELS[k]}
            </option>
          ))}
        </select>
      </label>
      <label>
        Comments to the author <span className="hint">(shared with the author when a decision is released)</span>
        <textarea rows={10} value={commentsToAuthor} onChange={(e) => setComments(e.target.value)} />
      </label>
      <label>
        Confidential comments to the editor <span className="hint">(never shown to the author)</span>
        <textarea rows={4} value={confidentialComments} onChange={(e) => setConfidential(e.target.value)} />
      </label>
      {saved && <p role="status">Draft saved.</p>}
      <div className="actions">
        <button type="submit" className="secondary">
          Save draft
        </button>
        <button type="button" onClick={() => void submit()}>
          Submit review
        </button>
      </div>
    </form>
  );
}
