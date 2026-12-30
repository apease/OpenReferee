import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from "react";
import { api, type Schemas } from "./api/client";

export type Me = Schemas["MeDto"];

interface AuthState {
  me: Me | null;
  loading: boolean;
  setMe: (me: Me | null) => void;
  refresh: () => Promise<void>;
  signOut: () => Promise<void>;
}

const AuthContext = createContext<AuthState | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [me, setMe] = useState<Me | null>(null);
  const [loading, setLoading] = useState(true);

  const refresh = useCallback(async () => {
    const { data } = await api.GET("/api/auth/me");
    setMe(data ?? null);
    setLoading(false);
  }, []);

  const signOut = useCallback(async () => {
    await api.POST("/api/auth/logout");
    setMe(null);
  }, []);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  return (
    <AuthContext.Provider value={{ me, loading, setMe, refresh, signOut }}>{children}</AuthContext.Provider>
  );
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth must be used inside AuthProvider");
  return ctx;
}

/** True if the user is an administrator or holds one of the roles in the venue. */
export function hasVenueRole(me: Me, venueId: number, ...roles: Schemas["VenueRoleDto"]["role"][]): boolean {
  return me.systemAdmin || me.roles.some((r) => r.venueId === venueId && roles.includes(r.role));
}
