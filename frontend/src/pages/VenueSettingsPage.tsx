import { useEffect, useState, type FormEvent } from "react";
import { Link, useParams } from "react-router";
import { api, errorMessage, type Schemas } from "../api/client";
import { ErrorMessage } from "../components/ErrorMessage";
import { TracksEditor } from "../components/TracksEditor";
import { VenueHeading } from "../components/VenueImage";
import { VenueImageEditor } from "../components/VenueImageEditor";
import { ANONYMITY_LABELS } from "../labels";

type Anonymity = Schemas["VenueDto"]["anonymity"];

/** Settings an administrator or the venue's editors may change. */
export function VenueSettingsPage() {
  const venueId = Number(useParams().venueId);
  const [venue, setVenue] = useState<Schemas["VenueDto"] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);
  const [imageVersion, setImageVersion] = useState(0);

  useEffect(() => {
    void api.GET("/api/venues/{venueId}", { params: { path: { venueId } } }).then(({ data }) => setVenue(data ?? null));
  }, [venueId]);

  if (!venue) return <p>Loading...</p>;

  async function save(e: FormEvent) {
    e.preventDefault();
    if (!venue) return;
    setError(null);
    setSaved(false);
    const { data, error, response } = await api.PATCH("/api/venues/{venueId}", {
      params: { path: { venueId } },
      body: {
        name: venue.name,
        description: venue.description,
        anonymity: venue.anonymity,
        submissionsOpen: venue.submissionsOpen,
        reviewDays: venue.reviewDays,
        holdDecisions: venue.holdDecisions,
        reviewCriteria: venue.reviewCriteria,
      },
    });
    if (data) {
      setVenue(data);
      setSaved(true);
    } else {
      setError(errorMessage(error, response));
    }
  }

  return (
    <section className="medium">
      <VenueHeading venue={venue} version={imageVersion}>
        {venue.name}: settings
      </VenueHeading>
      <p>
        <Link to={`/venues/${venueId}/submissions`}>Submissions</Link> &middot;{" "}
        <Link to={`/venues/${venueId}/people`}>People</Link>
      </p>
      <form onSubmit={save}>
        <label>
          Name
          <input required value={venue.name} onChange={(e) => setVenue({ ...venue, name: e.target.value })} />
        </label>
        <label>
          Description <span className="hint">(shown to authors choosing where to submit)</span>
          <textarea rows={4} value={venue.description} onChange={(e) => setVenue({ ...venue, description: e.target.value })} />
        </label>
        <label>
          Review anonymity
          <select value={venue.anonymity} onChange={(e) => setVenue({ ...venue, anonymity: e.target.value as Anonymity })}>
            {(Object.keys(ANONYMITY_LABELS) as Anonymity[]).map((a) => (
              <option key={a} value={a}>
                {ANONYMITY_LABELS[a]}
              </option>
            ))}
          </select>
        </label>
        <label className="check">
          <input
            type="checkbox"
            checked={venue.submissionsOpen}
            onChange={(e) => setVenue({ ...venue, submissionsOpen: e.target.checked })}
          />
          Accepting new submissions
        </label>
        <label className="check">
          <input
            type="checkbox"
            checked={venue.holdDecisions}
            onChange={(e) => setVenue({ ...venue, holdDecisions: e.target.checked })}
          />
          Hold decisions until they are released together (usual for conferences)
        </label>
        <label>
          Review period in days <span className="hint">(the default deadline for new invitations)</span>
          <input
            type="number"
            min={1}
            max={365}
            required
            value={venue.reviewDays}
            onChange={(e) => setVenue({ ...venue, reviewDays: Number(e.target.value) })}
          />
        </label>
        <CriteriaEditor criteria={venue.reviewCriteria} onChange={(reviewCriteria) => setVenue({ ...venue, reviewCriteria })} />
        <ErrorMessage message={error} />
        {saved && <p role="status">Saved.</p>}
        <button type="submit">Save settings</button>
      </form>
      <VenueImageEditor
        venue={venue}
        version={imageVersion}
        onChange={(updated) => {
          setVenue({ ...venue, hasImage: updated.hasImage });
          setImageVersion(Date.now());
        }}
      />
      {venue.kind === "CONFERENCE" && <TracksEditor venueId={venueId} />}
    </section>
  );
}

type Criterion = Schemas["ReviewCriterion"];

/** Edits the scored questions on the venue's review form. Changes apply to rounds opened afterwards. */
function CriteriaEditor({ criteria, onChange }: { criteria: Criterion[]; onChange: (c: Criterion[]) => void }) {
  const set = (i: number, change: Partial<Criterion>) => onChange(criteria.map((c, j) => (i === j ? { ...c, ...change } : c)));
  return (
    <fieldset>
      <legend>Review form</legend>
      <p className="hint">
        Each question is scored on a whole-number scale. Reviewers also give a recommendation, comments to the author and
        confidential comments to the editor. Changes apply to review rounds opened afterwards.
      </p>
      {criteria.map((c, i) => (
        <div className="author-row" key={i}>
          <label>
            Question
            <input required value={c.label} onChange={(e) => set(i, { label: e.target.value })} />
          </label>
          <label>
            Key
            <input required pattern={"[a-z][a-z0-9_]{0,39}"} size={12} value={c.key} onChange={(e) => set(i, { key: e.target.value })} />
          </label>
          <label>
            Guidance
            <input value={c.description ?? ""} onChange={(e) => set(i, { description: e.target.value })} />
          </label>
          <label>
            From
            <input type="number" min={0} max={99} style={{ width: "4rem" }} value={c.min} onChange={(e) => set(i, { min: Number(e.target.value) })} />
          </label>
          <label>
            To
            <input type="number" min={1} max={100} style={{ width: "4rem" }} value={c.max} onChange={(e) => set(i, { max: Number(e.target.value) })} />
          </label>
          <span className="row-actions">
            <button type="button" className="link" disabled={criteria.length === 1} onClick={() => onChange(criteria.filter((_, j) => j !== i))}>
              Remove
            </button>
          </span>
        </div>
      ))}
      <button
        type="button"
        className="secondary"
        onClick={() => onChange([...criteria, { key: `q${criteria.length + 1}`, label: "", description: "", min: 1, max: 5 }])}
      >
        Add question
      </button>
    </fieldset>
  );
}
