import { useEffect, useState } from "react";
import { Link } from "react-router";
import { api, type Schemas } from "../../api/client";
import { ASSIGNMENT_LABELS, formatDay } from "../../labels";

export function MyReviewsPage() {
  const [items, setItems] = useState<Schemas["AssignmentSummaryDto"][] | null>(null);

  useEffect(() => {
    void api.GET("/api/assignments/mine").then(({ data }) => setItems(data ?? []));
  }, []);

  if (!items) return <p>Loading...</p>;
  return (
    <section>
      <h1>My reviews</h1>
      {items.length === 0 ? (
        <p>You have no review invitations.</p>
      ) : (
        <table>
          <thead>
            <tr>
              <th scope="col">Paper</th>
              <th scope="col">Venue</th>
              <th scope="col">Round</th>
              <th scope="col">Status</th>
              <th scope="col">Due</th>
            </tr>
          </thead>
          <tbody>
            {items.map((a) => (
              <tr key={a.id}>
                <td>
                  <Link to={`/reviews/${a.id}`}>{a.title}</Link>
                </td>
                <td>{a.venueName}</td>
                <td>{a.roundNo}</td>
                <td>{ASSIGNMENT_LABELS[a.status]}</td>
                <td className={a.overdue ? "overdue" : undefined}>
                  {formatDay(a.dueAt)}
                  {a.overdue && " (overdue)"}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}
