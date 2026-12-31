import { useEffect, useState } from "react";
import { Link } from "react-router";
import { api, type Schemas } from "../../api/client";
import { STATUS_LABELS, formatDate } from "../../labels";

export function MySubmissionsPage() {
  const [items, setItems] = useState<Schemas["SubmissionSummaryDto"][] | null>(null);

  useEffect(() => {
    void api.GET("/api/submissions/mine").then(({ data }) => setItems(data ?? []));
  }, []);

  if (!items) return <p>Loading...</p>;
  return (
    <section>
      <h1>My submissions</h1>
      <p>
        <Link to="/submit">Submit a new paper</Link>
      </p>
      {items.length === 0 ? (
        <p>You have no submissions yet.</p>
      ) : (
        <SubmissionTable items={items} showVenue />
      )}
    </section>
  );
}

export function SubmissionTable({
  items,
  showVenue = false,
  showAuthors = false,
  showTrack = false,
}: {
  items: Schemas["SubmissionSummaryDto"][];
  showVenue?: boolean;
  showAuthors?: boolean;
  showTrack?: boolean;
}) {
  return (
    <table>
      <thead>
        <tr>
          <th scope="col">Title</th>
          {showVenue && <th scope="col">Venue</th>}
          {showTrack && <th scope="col">Track</th>}
          {showAuthors && <th scope="col">Authors</th>}
          <th scope="col">Status</th>
          <th scope="col">Version</th>
          <th scope="col">Submitted</th>
        </tr>
      </thead>
      <tbody>
        {items.map((s) => (
          <tr key={s.id}>
            <td>
              <Link to={`/submissions/${s.id}`}>{s.title}</Link>
            </td>
            {showVenue && <td>{s.venueName}</td>}
            {showTrack && <td>{s.trackName ?? "-"}</td>}
            {showAuthors && <td>{s.authorNames.join(", ")}</td>}
            <td>{STATUS_LABELS[s.status]}</td>
            <td>{s.currentVersion}</td>
            <td>{formatDate(s.submittedAt)}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
