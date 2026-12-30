import type { ReactNode } from "react";
import { Navigate, useLocation } from "react-router";
import { useAuth } from "../auth";

export function RequireAuth({ children, admin = false }: { children: ReactNode; admin?: boolean }) {
  const { me, loading } = useAuth();
  const location = useLocation();
  if (loading) return <p>Loading...</p>;
  if (!me) return <Navigate to="/login" state={{ from: location.pathname }} replace />;
  if (admin && !me.systemAdmin) return <p role="alert">Administrator access is required.</p>;
  return <>{children}</>;
}
