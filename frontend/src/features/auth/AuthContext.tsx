import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  type PropsWithChildren,
} from 'react';
import { AuthContext, type AuthContextValue } from '@/features/auth/auth-context';
import {
  getCurrentUser,
  initializeAuth,
  login as authLogin,
  logout as authLogout,
} from '@/services/auth-service';
import type { AuthUser } from '@/types/auth';

export function AuthProvider({ children }: PropsWithChildren) {
  const [user, setUser] = useState<AuthUser | null>(null);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [error, setError] = useState<unknown>(null);
  const initPromiseRef = useRef<Promise<AuthUser | null> | null>(null);

  useEffect(() => {
    let active = true;

    if (!initPromiseRef.current) {
      initPromiseRef.current = initializeAuth();
    }

    initPromiseRef.current
      .then((authenticatedUser) => {
        if (!active) {
          return;
        }
        setUser(authenticatedUser);
        setError(null);
      })
      .catch((initError: unknown) => {
        if (!active) {
          return;
        }
        setUser(null);
        setError(initError);
      })
      .finally(() => {
        if (!active) {
          return;
        }
        setIsLoading(false);
      });

    return () => {
      active = false;
    };
  }, []);

  const login = useCallback(() => {
    authLogin();
  }, []);

  const logout = useCallback(async () => {
    setError(null);
    try {
      await authLogout();
    } catch (logoutError: unknown) {
      setError(logoutError);
      throw logoutError;
    }
  }, []);

  const refreshUser = useCallback(async (): Promise<AuthUser | null> => {
    setIsLoading(true);
    setError(null);
    try {
      const currentUser = await getCurrentUser();
      setUser(currentUser);
      return currentUser;
    } catch (refreshError: unknown) {
      setError(refreshError);
      throw refreshError;
    } finally {
      setIsLoading(false);
    }
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      isLoading,
      isAuthenticated: user !== null,
      error,
      login,
      logout,
      refreshUser,
    }),
    [user, isLoading, error, login, logout, refreshUser],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
