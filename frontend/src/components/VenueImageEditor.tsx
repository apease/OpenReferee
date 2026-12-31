import { useState, type FormEvent } from "react";
import { api, errorMessage, type Schemas } from "../api/client";
import { ErrorMessage } from "./ErrorMessage";
import { VenueImage } from "./VenueImage";

/** Uploads, replaces or removes a venue's image, such as its logo. */
export function VenueImageEditor({
  venue,
  version,
  onChange,
}: {
  venue: Schemas["VenueDto"];
  version: number;
  onChange: (venue: Schemas["VenueDto"]) => void;
}) {
  const [file, setFile] = useState<File | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const path = { params: { path: { venueId: venue.id } } };

  async function upload(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!file) return;
    const form = e.currentTarget;
    setBusy(true);
    setError(null);
    const { data, error, response } = await api.POST("/api/venues/{venueId}/image", {
      ...path,
      body: { file: "" },
      bodySerializer: () => {
        const fd = new FormData();
        fd.append("file", file);
        return fd;
      },
    });
    setBusy(false);
    if (data) {
      onChange(data);
      setFile(null);
      form.reset();
    } else {
      setError(errorMessage(error, response));
    }
  }

  async function remove() {
    setError(null);
    const { data, error, response } = await api.DELETE("/api/venues/{venueId}/image", path);
    if (data) onChange(data);
    else setError(errorMessage(error, response));
  }

  return (
    <>
      <h2>Image</h2>
      <p className="hint">
        A logo or banner shown beside the venue&apos;s name. PNG, JPEG or GIF, up to 5 MB. It is shrunk to fit wherever
        it appears, so a wide logo on a plain or transparent background works best.
      </p>
      {venue.hasImage && (
        <p className="venue-image-preview">
          <VenueImage venueId={venue.id} hasImage size="large" version={version} />
        </p>
      )}
      <form onSubmit={upload} className="inline">
        <label>
          {venue.hasImage ? "Replace the image" : "Upload an image"}
          <input
            type="file"
            accept="image/png,image/jpeg,image/gif"
            required
            onChange={(e) => setFile(e.target.files?.[0] ?? null)}
          />
        </label>
        <button type="submit" disabled={busy || !file}>
          {busy ? "Uploading..." : "Upload"}
        </button>
        {venue.hasImage && (
          <button type="button" className="secondary" onClick={() => void remove()}>
            Remove image
          </button>
        )}
      </form>
      <ErrorMessage message={error} />
    </>
  );
}
