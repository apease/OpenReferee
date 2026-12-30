import { useEffect, useState, type FormEvent } from "react";
import { Link, useParams } from "react-router";
import { api, errorMessage, type Schemas } from "../api/client";
import { ErrorMessage } from "../components/ErrorMessage";
import { ANONYMITY_LABELS } from "../labels";

type Anonymity = Schemas["VenueDto"]["anonymity"];

/** Settings an administrator or the venue's editors may change. */
export function VenueSettingsPage() {
  const venueId = Number(useParams().venueId);
  const [venue, setVenue] = useState<Schemas["VenueDto"] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);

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
      <h1>{venue.name}: settings</h1>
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
        <ErrorMessage message={error} />
        {saved && <p role="status">Saved.</p>}
        <button type="submit">Save settings</button>
      </form>
    </section>
  );
}
