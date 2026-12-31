import { useEffect, useState, type FormEvent } from "react";
import { api, errorMessage, type Schemas } from "../api/client";
import { OUTCOME_LABELS, formatDate } from "../labels";
import { ErrorMessage } from "./ErrorMessage";

type Outcome = Schemas["DecisionDto"]["outcome"];
type Status = Schemas["SubmissionDto"]["status"];

/** Lets the handling editor choose an outcome, edit the drafted letter and send the decision. */
export function DecisionPanel({ submissionId, status, onDecided }: { submissionId: number; status: Status; onDecided: () => void }) {
  const [options, setOptions] = useState<Outcome[]>([]);
  const [held, setHeld] = useState(false);
  const [pending, setPending] = useState<Schemas["DecisionDto"] | null>(null);
  const [savedNote, setSavedNote] = useState<string | null>(null);
  const [outcome, setOutcome] = useState<Outcome | "">("");
  const [letter, setLetter] = useState("");
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    void api
      .GET("/api/submissions/{submissionId}/decision-options", { params: { path: { submissionId } } })
      .then(({ data }) => {
        setOptions(data?.outcomes ?? []);
        setHeld(data?.held ?? false);
        setPending(data?.pending ?? null);
        if (data?.pending) {
          setOutcome(data.pending.outcome);
          setLetter(data.pending.letter);
        } else {
          setOutcome("");
          setLetter("");
        }
      });
  }, [submissionId, status, savedNote]);

  async function choose(next: Outcome | "") {
    setOutcome(next);
    if (!next) return;
    const { data } = await api.GET("/api/submissions/{submissionId}/decision-letter", {
      params: { path: { submissionId }, query: { outcome: next } },
    });
    if (data) setLetter(data.letter);
  }

  async function send(e: FormEvent) {
    e.preventDefault();
    if (pending) {
      if (!outcome) return;
      setError(null);
      const res = await api.PUT("/api/decisions/{decisionId}", {
        params: { path: { decisionId: pending.id } },
        body: { outcome, letter },
      });
      if (res.data) {
        setSavedNote(`Saved at ${new Date().toLocaleTimeString()}.`);
        onDecided();
      } else setError(errorMessage(res.error, res.response));
      return;
    }
    if (held) {
      if (!outcome || !confirm(`Record the decision "${OUTCOME_LABELS[outcome]}"? It will be held until released.`)) return;
      setError(null);
      const res = await api.POST("/api/submissions/{submissionId}/decisions", {
        params: { path: { submissionId } },
        body: { outcome, letter },
      });
      if (res.data) {
        setSavedNote("Recorded; awaiting release.");
        onDecided();
      } else setError(errorMessage(res.error, res.response));
      return;
    }
    if (!outcome || !confirm(`Send the decision "${OUTCOME_LABELS[outcome]}" to the authors? It cannot be undone.`)) return;
    setError(null);
    const { data, error, response } = await api.POST("/api/submissions/{submissionId}/decisions", {
      params: { path: { submissionId } },
      body: { outcome, letter },
    });
    if (data) onDecided();
    else setError(errorMessage(error, response));
  }

  if (options.length === 0 && !pending) return null;
  const choices = pending ? (status === "DECISION" ? (Object.keys(OUTCOME_LABELS) as Outcome[]) : ["REJECT" as Outcome]) : options;
  return (
    <>
      <h2>Decision</h2>
      {pending && (
        <p className="notice" role="note">
          A decision of "{OUTCOME_LABELS[pending.outcome]}" is awaiting release. You can still change it here; the authors
          will see it when the venue's decisions are released.
        </p>
      )}
      {held && !pending && <p className="hint">This venue holds decisions until they are released together.</p>}
      {status !== "DECISION" && <p className="hint">Before review, a paper can only be rejected (a desk rejection).</p>}
      <form onSubmit={send}>
        <label>
          Outcome
          <select value={outcome} onChange={(e) => void choose(e.target.value as Outcome | "")}>
            <option value="">Choose...</option>
            {choices.map((o) => (
              <option key={o} value={o}>
                {OUTCOME_LABELS[o]}
              </option>
            ))}
          </select>
        </label>
        {outcome && (
          <>
            <label>
              Letter to the authors{" "}
              <span className="hint">(the reviewers' comments to the authors are attached automatically, without names)</span>
              <textarea rows={14} required value={letter} onChange={(e) => setLetter(e.target.value)} />
            </label>
            <ErrorMessage message={error} />
            {savedNote && <p role="status">{savedNote}</p>}
            <button type="submit">{pending ? "Save changes" : held ? "Record decision" : "Send decision"}</button>
          </>
        )}
      </form>
    </>
  );
}

/** Decisions with their letters and the reviewers' comments, as the viewer is allowed to see them. */
export function DecisionList({ submissionId, status, refreshKey = 0 }: { submissionId: number; status: Status; refreshKey?: number }) {
  const [items, setItems] = useState<Schemas["DecisionDto"][]>([]);

  useEffect(() => {
    void api
      .GET("/api/submissions/{submissionId}/decisions", { params: { path: { submissionId } } })
      .then(({ data }) => setItems(data ?? []));
  }, [submissionId, status, refreshKey]);

  if (items.length === 0) return null;
  return (
    <>
      <h2>Decisions</h2>
      {items
        .slice()
        .reverse()
        .map((d, i) => (
          <details key={d.id} className="review-details" open={i === 0}>
            <summary>
              {OUTCOME_LABELS[d.outcome]} on version {d.versionNo}, {formatDate(d.releasedAt ?? d.decidedAt)}
              {!d.releasedAt && " (awaiting release)"}
            </summary>
            <p className="prewrap letter">{d.letter}</p>
            {d.reviews.map((r) => (
              <div key={r.label}>
                <h4>
                  {r.label}
                  {r.reviewerName && ` (${r.reviewerName})`}
                </h4>
                <p className="prewrap">{r.commentsToAuthor}</p>
              </div>
            ))}
          </details>
        ))}
    </>
  );
}
