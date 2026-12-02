export type UserRole = "STUDENT" | "ADMIN";

export interface AuthUser {
  id: number;
  username: string;
  email: string;
  role: UserRole;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: "Bearer";
  expiresAt: string;
  user: AuthUser;
}

export interface SignupInput {
  username: string;
  email: string;
  password: string;
  displayName: string;
}
