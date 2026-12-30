import type { Schemas } from "../api/client";

/** Reminds authors that anonymised review depends on the PDF itself carrying no names. */
export function BlindNotice({ anonymity }: { anonymity: Schemas["VenueDto"]["anonymity"] }) {
  if (anonymity !== "DOUBLE_BLIND") return null;
  return (
    <p className="notice" role="note">
      This venue uses double-blind review. Remove the authors' names, affiliations and acknowledgements from the PDF
      itself, and check its document properties: the system hides the author list from reviewers but cannot edit your
      file.
    </p>
  );
}
