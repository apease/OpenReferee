import { useEffect, useState, type FormEvent } from "react";
import { api, errorMessage, type Schemas } from "../api/client";
import { OUTCOME_LABELS, formatDate } from "../labels";
import { ErrorMessage } from "./ErrorMessage";

type Outcome = Schemas["DecisionDto"]["outcome"];
type Status = Schemas["SubmissionDto"]["status"];

/** Lets the handling editor choose an outcome, edit the drafted letter and send the decision. */
export function DecisionPanel({ submissionId, status, onDecided }: { submissionId: number; status: Status; onDecided: () => void }) {
  const [options, setOptions] = useState<Outcome[]>([]);
  const [outcome, setOutcome] = useState<Outcome | "">("");
  const [letter, setLetter] = useState("");
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    void api
      .GET("/api/submissions/{submissionId}/decision-options", { params: { path: { submissionId } } })
      .then(({ data }) => setOptions(data?.outcomes ?? []));
    setOutcome("");
    setLetter("");
  }, [submissionId, status]);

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
    if (!outcome || !confirm(`Send the decision "${OUTCOME_LABELS[outcome]}" to the authors? It cannot be undone.`)) return;
    setError(null);
    const { data, error, response } = await api.POST("/api/submissions/{submissionId}/decisions", {
      params: { path: { submissionId } },
      body: { outcome, letter },
    });
    if (data) onDecided();
    else setError(errorMessage(error, response));
  }

  if (options.length === 0) return null;
  return (
    <>
      <h2>Decision</h2>
      {status !== "DECISION" && <p className="hint">Before review, a paper can only be rejected (a desk rejection).</p>}
      <form onSubmit={send}>
        <label>
          Outcome
          <select value={outcome} onChange={(e) => void choose(e.target.value as Outcome | "")}>
            <option value="">Choose...</option>
            {options.map((o) => (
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
            <button type="submit">Send decision</button>
          </>
        )}
      </form>
    </>
  );
}

/** Decisions with their letters and the reviewers' comments, as the viewer is allowed to see them. */
export function DecisionList({ submissionId, status }: { submissionId: number; status: Status }) {
  const [items, setItems] = useState<Schemas["DecisionDto"][]>([]);

  useEffect(() => {
    void api
      .GET("/api/submissions/{submissionId}/decisions", { params: { path: { submissionId } } })
      .then(({ data }) => setItems(data ?? []));
  }, [submissionId, status]);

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
