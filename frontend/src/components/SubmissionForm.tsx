import { useState, type FormEvent } from "react";
import type { Schemas } from "../api/client";
import { ErrorMessage } from "./ErrorMessage";

type Request = Schemas["SubmissionRequest"];
type AuthorRow = { name: string; email: string; affiliation: string; corresponding: boolean };

const emptyAuthor: AuthorRow = { name: "", email: "", affiliation: "", corresponding: false };

/** Edits a paper's title, abstract, keywords and authors. Completeness is checked on submission. */
export function SubmissionForm({
  initial,
  submitLabel,
  onSave,
  isRevision = false,
}: {
  initial?: Request;
  submitLabel: string;
  isRevision?: boolean;
  onSave: (req: Request) => Promise<string | null>;
}) {
  const [title, setTitle] = useState(initial?.title ?? "");
  const [abstractText, setAbstract] = useState(initial?.abstractText ?? "");
  const [keywords, setKeywords] = useState((initial?.keywords ?? []).join(", "));
  const [authors, setAuthors] = useState<AuthorRow[]>(
    initial?.authors.map((a) => ({
      name: a.name,
      email: a.email ?? "",
      affiliation: a.affiliation ?? "",
      corresponding: a.corresponding ?? false,
    })) ?? [{ ...emptyAuthor, corresponding: true }],
  );
  const [response, setResponse] = useState(initial?.responseToReviewers ?? "");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  function setAuthor(i: number, change: Partial<AuthorRow>) {
    setAuthors(authors.map((a, j) => (i === j ? { ...a, ...change } : a)));
  }

  function move(i: number, by: number) {
    const next = [...authors];
    [next[i], next[i + by]] = [next[i + by], next[i]];
    setAuthors(next);
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(
      await onSave({
        title,
        abstractText,
        keywords: keywords
          .split(",")
          .map((k) => k.trim())
          .filter(Boolean),
        authors: authors.map((a) => ({ ...a, email: a.email || undefined })),
        responseToReviewers: isRevision ? response : undefined,
      }),
    );
    setBusy(false);
  }

  return (
    <form onSubmit={submit}>
      <label>
        Title
        <input required maxLength={500} value={title} onChange={(e) => setTitle(e.target.value)} />
      </label>
      <label>
        Abstract
        <textarea rows={8} maxLength={10000} value={abstractText} onChange={(e) => setAbstract(e.target.value)} />
      </label>
      <label>
        Keywords <span className="hint">(separated by commas)</span>
        <input value={keywords} onChange={(e) => setKeywords(e.target.value)} />
      </label>

      <fieldset>
        <legend>Authors, in byline order</legend>
        {authors.map((a, i) => (
          <div className="author-row" key={i}>
            <label>
              Name
              <input required value={a.name} onChange={(e) => setAuthor(i, { name: e.target.value })} />
            </label>
            <label>
              Email
              <input type="email" value={a.email} onChange={(e) => setAuthor(i, { email: e.target.value })} />
            </label>
            <label>
              Affiliation
              <input value={a.affiliation} onChange={(e) => setAuthor(i, { affiliation: e.target.value })} />
            </label>
            <label className="check">
              <input type="checkbox" checked={a.corresponding} onChange={(e) => setAuthor(i, { corresponding: e.target.checked })} />
              Corresponding
            </label>
            <span className="row-actions">
              <button type="button" className="link" disabled={i === 0} onClick={() => move(i, -1)} aria-label={`Move author ${i + 1} up`}>
                Up
              </button>
              <button
                type="button"
                className="link"
                disabled={i === authors.length - 1}
                onClick={() => move(i, 1)}
                aria-label={`Move author ${i + 1} down`}
              >
                Down
              </button>
              <button
                type="button"
                className="link"
                disabled={authors.length === 1}
                onClick={() => setAuthors(authors.filter((_, j) => j !== i))}
                aria-label={`Remove author ${i + 1}`}
              >
                Remove
              </button>
            </span>
          </div>
        ))}
        <button type="button" className="secondary" onClick={() => setAuthors([...authors, { ...emptyAuthor }])}>
          Add author
        </button>
      </fieldset>

      {isRevision && (
        <label>
          Response to the reviewers <span className="hint">(how you addressed each comment; shown to the editor and reviewers)</span>
          <textarea rows={8} value={response} onChange={(e) => setResponse(e.target.value)} />
        </label>
      )}

      <ErrorMessage message={error} />
      <button type="submit" disabled={busy}>
        {submitLabel}
      </button>
    </form>
  );
}
