import type { ReactNode } from "react";
import { apiUrl } from "../api/client";

/** How much room the image gets: a page heading, a card, or a table row. */
export type VenueImageSize = "large" | "medium" | "small";

/**
 * A venue's image, scaled down to fit its slot while keeping its shape. Renders nothing when the
 * venue has no image. `version` forces a reload after the image changes on the same page.
 */
export function VenueImage({
  venueId,
  hasImage,
  size,
  version,
}: {
  venueId: number;
  hasImage: boolean;
  size: VenueImageSize;
  version?: number;
}) {
  if (!hasImage) return null;
  const src = apiUrl(`/api/venues/${venueId}/image`) + (version ? `?v=${version}` : "");
  return <img className={`venue-image venue-image-${size}`} src={src} alt="" decoding="async" />;
}

/** A page heading with the venue's image beside it, wrapping under it on narrow screens. */
export function VenueHeading({
  venue,
  version,
  children,
}: {
  venue: { id: number; hasImage: boolean } | null;
  version?: number;
  children: ReactNode;
}) {
  return (
    <div className="venue-heading">
      {venue && <VenueImage venueId={venue.id} hasImage={venue.hasImage} size="large" version={version} />}
      <h1>{children}</h1>
    </div>
  );
}

/** A venue name with a small image before it, for tables and lists. */
export function VenueName({ id, name, hasImage }: { id: number; name: string; hasImage: boolean }) {
  return (
    <>
      <VenueImage venueId={id} hasImage={hasImage} size="small" />
      {name}
    </>
  );
}
