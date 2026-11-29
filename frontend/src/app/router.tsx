import { Navigate, Route, Routes } from 'react-router-dom';
import { AppLayout } from '@/components/layout/AppLayout';
import { LoginPage } from '@/features/auth/LoginPage';
import { ProtectedRoute } from '@/features/auth/ProtectedRoute';
import { DashboardPage } from '@/features/dashboard/DashboardPage';
import { WorkspaceEntryPage } from '@/features/workspaces/WorkspaceEntryPage';
import { WorkspaceOnboardingPage } from '@/features/workspaces/WorkspaceOnboardingPage';
import { WorkspaceSelectorPage } from '@/features/workspaces/WorkspaceSelectorPage';

export function AppRouter() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route element={<ProtectedRoute />}>
        <Route element={<AppLayout />}>
          <Route path="/" element={<WorkspaceEntryPage />} />
          <Route path="/onboarding" element={<WorkspaceOnboardingPage />} />
          <Route path="/workspaces" element={<WorkspaceSelectorPage />} />
          <Route path="/workspaces/:tenantId" element={<DashboardPage />} />
        </Route>
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
