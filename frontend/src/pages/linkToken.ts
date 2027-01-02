import { useState } from "react";

/**
 * The token from an emailed link's `?token=` parameter, read once. It is then removed from
 * the address bar so that it does not linger in the browser history.
 */
export function useLinkToken(): string {
  const [token] = useState(() => {
    const params = new URLSearchParams(window.location.search);
    const value = params.get("token") ?? "";
    if (value) {
      params.delete("token");
      const query = params.toString();
      window.history.replaceState(window.history.state, "", window.location.pathname + (query ? `?${query}` : ""));
    }
    return value;
  });
  return token;
}
