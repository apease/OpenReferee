import { Link } from "react-router";
import { useAuth } from "../auth";
import { VenueName } from "../components/VenueImage";
import { ROLE_LABELS } from "../labels";

export function HomePage() {
  const { me } = useAuth();
  if (!me) return null;

  const venues = new Map<number, { name: string; kind: string; hasImage: boolean; roles: (keyof typeof ROLE_LABELS)[] }>();
  for (const r of me.roles) {
    const v = venues.get(r.venueId) ?? { name: r.venueName, kind: r.venueKind, hasImage: r.venueHasImage, roles: [] };
    v.roles.push(r.role);
    venues.set(r.venueId, v);
  }

  return (
    <section>
      <h1>My venues</h1>
      {venues.size === 0 ? (
        <p>
          You do not hold a role in any journal or conference yet. <Link to="/submit">Submit a paper</Link> to get
          started.
        </p>
      ) : (
        <table>
          <thead>
            <tr>
              <th scope="col">Venue</th>
              <th scope="col">Type</th>
              <th scope="col">Your roles</th>
              <th scope="col">
                <span className="visually-hidden">Actions</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {[...venues.entries()].map(([id, v]) => (
              <tr key={id}>
                <td>
                  <VenueName id={id} name={v.name} hasImage={v.hasImage} />
                </td>
                <td>{v.kind === "JOURNAL" ? "Journal" : "Conference"}</td>
                <td>{v.roles.map((r) => ROLE_LABELS[r]).join(", ")}</td>
                <td>
                  {v.roles.includes("REVIEWER") && (
                    <>
                      <Link to="/reviews">Reviews</Link>{" "}
                    </>
                  )}
                  {(me.systemAdmin || v.roles.includes("EDITOR")) && (
                    <>
                      <Link to={`/venues/${id}/submissions`}>Submissions</Link> &middot;{" "}
                      <Link to={`/venues/${id}/settings`}>Settings</Link> &middot;{" "}
                      <Link to={`/venues/${id}/people`}>People</Link>
                    </>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}
