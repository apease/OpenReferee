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

export const ROLE_LABELS: Record<Schemas["UserVenueRoleDto"]["role"], string> = {
  EDITOR: "Editor",
  REVIEWER: "Reviewer",
  SUBMITTER: "Submitter",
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

export const ASSIGNMENT_LABELS: Record<Schemas["EditorAssignmentDto"]["status"], string> = {
  INVITED: "Invited",
  ACCEPTED: "Accepted",
  DECLINED: "Declined",
  SUBMITTED: "Review submitted",
  CANCELLED: "Cancelled",
};

export const RECOMMENDATION_LABELS: Record<NonNullable<Schemas["ReviewDto"]["recommendation"]>, string> = {
  ACCEPT: "Accept",
  MINOR_REVISION: "Minor revision",
  MAJOR_REVISION: "Major revision",
  REJECT: "Reject",
};

export const OUTCOME_LABELS: Record<Schemas["DecisionDto"]["outcome"], string> = {
  ACCEPT: "Accept",
  MINOR_REVISION: "Minor revision",
  MAJOR_REVISION: "Major revision",
  REJECT: "Reject",
};

/** An ISO instant as the value of a datetime-local input, in local time. */
export function toLocalInput(iso: string | null | undefined): string {
  if (!iso) return "";
  const d = new Date(iso);
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export function fromLocalInput(value: string): string | undefined {
  return value ? new Date(value).toISOString() : undefined;
}

export function formatDay(iso: string): string {
  return new Date(iso).toLocaleDateString(undefined, { year: "numeric", month: "short", day: "numeric" });
}

/** The date part of an ISO instant in local time, for a date input. */
export function toDateInput(iso: string): string {
  const d = new Date(iso);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

/** The end of the given local day, as an ISO instant. */
export function endOfDay(date: string): string {
  return new Date(`${date}T23:59:59`).toISOString();
}
