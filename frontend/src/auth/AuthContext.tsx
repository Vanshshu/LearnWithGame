import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import { ApiError, apiRequest } from "../api/client";
import type { AuthResponse, AuthUser, SignupInput } from "./types";

type AuthStatus = "loading" | "authenticated" | "anonymous" | "error";

interface AuthContextValue {
  user: AuthUser | null;
  status: AuthStatus;
  refreshSession: () => Promise<void>;
  login: (identifier: string, password: string) => Promise<void>;
  signup: (input: SignupInput) => Promise<void>;
  logout: () => Promise<void>;
}

const TOKEN_KEY = "learning.accessToken";
const AuthContext = createContext<AuthContextValue | null>(null);

function saveAuth(response: AuthResponse): AuthUser {
  sessionStorage.setItem(TOKEN_KEY, response.accessToken);
  return response.user;
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<AuthUser | null>(null);
  const [status, setStatus] = useState<AuthStatus>("loading");

  const refreshSession = useCallback(async () => {
    const token = sessionStorage.getItem(TOKEN_KEY);
    if (!token) {
      setUser(null);
      setStatus("anonymous");
      return;
    }
    setStatus("loading");
    try {
      const currentUser = await apiRequest<AuthUser>("/auth/me", { token });
      setUser(currentUser);
      setStatus("authenticated");
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) {
        sessionStorage.removeItem(TOKEN_KEY);
        setUser(null);
        setStatus("anonymous");
        return;
      }
      setStatus("error");
    }
  }, []);

  useEffect(() => {
    void refreshSession();
  }, [refreshSession]);

  const login = useCallback(async (identifier: string, password: string) => {
    const response = await apiRequest<AuthResponse>("/auth/login", {
      method: "POST",
      body: { identifier, password },
    });
    setUser(saveAuth(response));
    setStatus("authenticated");
  }, []);

  const signup = useCallback(async (input: SignupInput) => {
    const response = await apiRequest<AuthResponse>("/auth/signup", {
      method: "POST",
      body: input,
    });
    setUser(saveAuth(response));
    setStatus("authenticated");
  }, []);

  const logout = useCallback(async () => {
    const token = sessionStorage.getItem(TOKEN_KEY);
    try {
      if (token) {
        await apiRequest<void>("/auth/logout", { method: "POST", token });
      }
    } finally {
      sessionStorage.removeItem(TOKEN_KEY);
      setUser(null);
      setStatus("anonymous");
    }
  }, []);

  const value = useMemo(
    () => ({ user, status, refreshSession, login, signup, logout }),
    [user, status, refreshSession, login, signup, logout],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error("useAuth must be used within AuthProvider");
  }
  return context;
}
