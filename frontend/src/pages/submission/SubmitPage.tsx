import { useEffect, useState } from "react";
import { Link } from "react-router";
import { api, type Schemas } from "../../api/client";
import { VenueImage } from "../../components/VenueImage";
import { ANONYMITY_LABELS, kindLabel } from "../../labels";

/** Venues currently accepting submissions. */
export function SubmitPage() {
  const [venues, setVenues] = useState<Schemas["VenueDto"][] | null>(null);

  useEffect(() => {
    void api.GET("/api/venues").then(({ data }) => setVenues((data ?? []).filter((v) => v.submissionsOpen)));
  }, []);

  if (!venues) return <p>Loading...</p>;
  return (
    <section>
      <h1>Submit a paper</h1>
      {venues.length === 0 ? (
        <p>No venue is accepting submissions at the moment.</p>
      ) : (
        <ul className="cards">
          {venues.map((v) => (
            <li key={v.id}>
              <VenueImage venueId={v.id} hasImage={v.hasImage} size="medium" />
              <h2>{v.name}</h2>
              <p className="hint">
                {kindLabel(v.kind)} &middot; {ANONYMITY_LABELS[v.anonymity]} review
              </p>
              {v.description && <p>{v.description}</p>}
              <Link to={`/venues/${v.id}/submit`}>Start a submission</Link>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
