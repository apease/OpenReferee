import { useEffect, useState } from "react";
import { Link, useParams } from "react-router";
import { api, errorMessage, type Schemas } from "../../api/client";
import { VenueHeading } from "../../components/VenueImage";
import { ErrorMessage } from "../../components/ErrorMessage";
import { STATUS_LABELS } from "../../labels";
import { BulkAssignPanel, PendingDecisionsPanel } from "../../components/ConferenceTools";
import { SubmissionTable } from "./MySubmissionsPage";

type Status = Schemas["SubmissionDto"]["status"];

/** The editor's queue for one venue. Papers the editor is an author of are left out. */
export function VenueSubmissionsPage() {
  const venueId = Number(useParams().venueId);
  const [venue, setVenue] = useState<Schemas["VenueDto"] | null>(null);
  const [status, setStatus] = useState<Status | "">("");
  const [tracks, setTracks] = useState<Schemas["TrackDto"][]>([]);
  const [trackId, setTrackId] = useState<number | undefined>(undefined);
  const [refreshKey, setRefreshKey] = useState(0);
  const [items, setItems] = useState<Schemas["SubmissionSummaryDto"][] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    void api.GET("/api/venues/{venueId}", { params: { path: { venueId } } }).then(({ data }) => setVenue(data ?? null));
    void api.GET("/api/venues/{venueId}/tracks", { params: { path: { venueId } } }).then(({ data }) => setTracks(data ?? []));
  }, [venueId]);

  useEffect(() => {
    void api
      .GET("/api/venues/{venueId}/submissions", {
        params: { path: { venueId }, query: { status: status || undefined, trackId } },
      })
      .then(({ data, error, response }) => {
        if (data) setItems(data);
        else setError(errorMessage(error, response));
      });
  }, [venueId, status, trackId, refreshKey]);

  return (
    <section>
      <VenueHeading venue={venue}>{venue ? venue.name : "Venue"}: submissions</VenueHeading>
      <p>
        <Link to={`/venues/${venueId}/settings`}>Venue settings</Link> &middot;{" "}
        <Link to={`/venues/${venueId}/report`}>Report</Link> &middot;{" "}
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
        {tracks.length > 0 && (
          <label>
            Track
            <select value={trackId ?? ""} onChange={(e) => setTrackId(e.target.value ? Number(e.target.value) : undefined)}>
              <option value="">All</option>
              {tracks.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name}
                </option>
              ))}
            </select>
          </label>
        )}
      </div>
      <ErrorMessage message={error} />
      {items && (items.length === 0 ? <p>No submissions.</p> : <SubmissionTable items={items} showAuthors showTrack={tracks.length > 0} />)}
      <BulkAssignPanel venueId={venueId} trackId={trackId} onApplied={() => setRefreshKey((k) => k + 1)} />
      <PendingDecisionsPanel venueId={venueId} trackId={trackId} refreshKey={refreshKey} />
    </section>
  );
}
