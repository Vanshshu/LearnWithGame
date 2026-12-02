import { Navigate, Outlet, useLocation } from "react-router-dom";
import { useAuth } from "./AuthContext";
import { StatusPanel } from "../components/StatusPanel";

export function AuthGuard() {
  const { status, refreshSession } = useAuth();
  const location = useLocation();

  if (status === "loading") {
    return <StatusPanel kind="loading" />;
  }
  if (status === "error") {
    return <StatusPanel kind="error" onRetry={() => void refreshSession()} />;
  }
  if (status !== "authenticated") {
    return <Navigate to="/login" replace state={{ from: location }} />;
  }
  return <Outlet />;
}

export function RoleGuard({ role }: { role: "ADMIN" | "STUDENT" }) {
  const { user } = useAuth();
  if (user?.role !== role) {
    return <Navigate to={user?.role === "ADMIN" ? "/admin" : "/dashboard"} replace />;
  }
  return <Outlet />;
}
