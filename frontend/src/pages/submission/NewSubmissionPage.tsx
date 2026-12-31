import { useEffect, useState } from "react";
import { useNavigate, useParams } from "react-router";
import { api, errorMessage, type Schemas } from "../../api/client";
import { BlindNotice } from "../../components/BlindNotice";
import { SubmissionForm } from "../../components/SubmissionForm";
import { VenueHeading } from "../../components/VenueImage";

export function NewSubmissionPage() {
  const venueId = Number(useParams().venueId);
  const navigate = useNavigate();
  const [venue, setVenue] = useState<Schemas["VenueDto"] | null>(null);
  const [tracks, setTracks] = useState<Schemas["TrackDto"][]>([]);

  useEffect(() => {
    void api.GET("/api/venues/{venueId}/tracks", { params: { path: { venueId } } }).then(({ data }) => setTracks(data ?? []));
  }, [venueId]);

  useEffect(() => {
    void api.GET("/api/venues/{venueId}", { params: { path: { venueId } } }).then(({ data }) => setVenue(data ?? null));
  }, [venueId]);

  return (
    <section className="medium">
      <VenueHeading venue={venue}>New submission{venue && ` to ${venue.name}`}</VenueHeading>
      {venue && <BlindNotice anonymity={venue.anonymity} />}
      <p>Save a draft first; you can upload the PDF and submit on the next page.</p>
      <SubmissionForm
        submitLabel="Save draft"
        tracks={tracks}
        onSave={async (body) => {
          const { data, error, response } = await api.POST("/api/venues/{venueId}/submissions", {
            params: { path: { venueId } },
            body,
          });
          if (!data) return errorMessage(error, response);
          navigate(`/submissions/${data.id}`);
          return null;
        }}
      />
    </section>
  );
}
