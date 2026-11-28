export interface AuthUser {
  sub: string;
  email: string | null;
  name: string | null;
  username: string | null;
  emailVerified: boolean;
}

export interface LogoutResponse {
  logoutUrl: string;
}
