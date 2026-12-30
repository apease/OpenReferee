import { useEffect, useState } from "react";
import { Link, useParams } from "react-router";
import { api, errorMessage, type Schemas } from "../../api/client";
import { ErrorMessage } from "../../components/ErrorMessage";
import { STATUS_LABELS } from "../../labels";
import { SubmissionTable } from "./MySubmissionsPage";

type Status = Schemas["SubmissionDto"]["status"];

/** The editor's queue for one venue. Papers the editor is an author of are left out. */
export function VenueSubmissionsPage() {
  const venueId = Number(useParams().venueId);
  const [venue, setVenue] = useState<Schemas["VenueDto"] | null>(null);
  const [status, setStatus] = useState<Status | "">("");
  const [items, setItems] = useState<Schemas["SubmissionSummaryDto"][] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    void api.GET("/api/venues/{venueId}", { params: { path: { venueId } } }).then(({ data }) => setVenue(data ?? null));
  }, [venueId]);

  useEffect(() => {
    void api
      .GET("/api/venues/{venueId}/submissions", {
        params: { path: { venueId }, query: { status: status || undefined } },
      })
      .then(({ data, error, response }) => {
        if (data) setItems(data);
        else setError(errorMessage(error, response));
      });
  }, [venueId, status]);

  return (
    <section>
      <h1>{venue ? venue.name : "Venue"}: submissions</h1>
      <p>
        <Link to={`/venues/${venueId}/settings`}>Venue settings</Link> &middot;{" "}
        <Link to={`/venues/${venueId}/people`}>People</Link>
      </p>
      <div className="inline">
        <label>
          Status
          <select value={status} onChange={(e) => setStatus(e.target.value as Status | "")}>
            <option value="">All</option>
            {(Object.keys(STATUS_LABELS) as Status[])
              .filter((s) => s !== "DRAFT")
              .map((s) => (
                <option key={s} value={s}>
                  {STATUS_LABELS[s]}
                </option>
              ))}
          </select>
        </label>
      </div>
      <ErrorMessage message={error} />
      {items && (items.length === 0 ? <p>No submissions.</p> : <SubmissionTable items={items} showAuthors />)}
    </section>
  );
}
