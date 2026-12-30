import type { Schemas } from "./api/client";

export const STATUS_LABELS: Record<Schemas["SubmissionDto"]["status"], string> = {
  DRAFT: "Draft",
  SUBMITTED: "Submitted",
  SCREENING: "Screening",
  UNDER_REVIEW: "Under review",
  DECISION: "Awaiting decision",
  ACCEPTED: "Accepted",
  REJECTED: "Rejected",
  REVISION_REQUESTED: "Revision requested",
};

export const ANONYMITY_LABELS: Record<Schemas["VenueDto"]["anonymity"], string> = {
  DOUBLE_BLIND: "Double-blind",
  SINGLE_BLIND: "Single-blind",
  OPEN: "Open",
};

export function kindLabel(kind: Schemas["VenueDto"]["kind"]): string {
  return kind === "JOURNAL" ? "Journal" : "Conference";
}

export function formatDate(iso: string | null | undefined): string {
  return iso ? new Date(iso).toLocaleString() : "-";
}

export function formatBytes(n: number | null | undefined): string {
  if (n == null) return "-";
  if (n < 1024) return `${n} B`;
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`;
  return `${(n / 1024 / 1024).toFixed(1)} MB`;
}
