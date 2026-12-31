import createClient, { type Middleware } from "openapi-fetch";
import type { components, paths } from "./schema";

/** Request and response types from the generated OpenAPI schema. */
export type Schemas = components["schemas"];

/** The path the app is served under, without a trailing slash; empty at the site root. */
export const BASE_PATH = import.meta.env.BASE_URL.replace(/\/+$/, "");

/** The browser URL of an API path, for links and downloads that bypass the typed client. */
export function apiUrl(path: string): string {
  return BASE_PATH + path;
}

const CSRF_COOKIE = "XSRF-TOKEN";
const CSRF_HEADER = "X-XSRF-TOKEN";
const SAFE_METHODS = new Set(["GET", "HEAD", "OPTIONS"]);

function readCookie(name: string): string | undefined {
  return document.cookie
    .split("; ")
    .find((c) => c.startsWith(name + "="))
    ?.slice(name.length + 1);
}

/** Echoes the CSRF cookie in a header on every state-changing request, fetching it first if needed. */
const csrf: Middleware = {
  async onRequest({ request }) {
    if (SAFE_METHODS.has(request.method)) return undefined;
    if (!readCookie(CSRF_COOKIE)) {
      await fetch(apiUrl("/api/auth/csrf"), { credentials: "same-origin" });
    }
    const token = readCookie(CSRF_COOKIE);
    if (token) request.headers.set(CSRF_HEADER, decodeURIComponent(token));
    return request;
  },
};

export const api = createClient<paths>({ baseUrl: BASE_PATH, credentials: "same-origin" });
api.use(csrf);

/** A readable message for a failed API call. */
export function errorMessage(error: unknown, response: Response): string {
  if (error && typeof error === "object" && "detail" in error && typeof error.detail === "string") {
    return error.detail;
  }
  switch (response.status) {
    case 401:
      return "Please sign in again.";
    case 403:
      return "You do not have permission to do that.";
    case 404:
      return "Not found.";
    default:
      return `Request failed (${response.status}).`;
  }
}
