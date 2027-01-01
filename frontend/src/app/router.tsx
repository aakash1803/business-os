import { featureFlags } from '@/lib/features';
import { Navigate, Route, Routes } from 'react-router-dom';
import { AppLayout } from '@/components/layout/AppLayout';
import { AiListPage } from '@/features/ai/AiListPage';
import { AiWorkPage } from '@/features/ai/AiWorkPage';
import { PromptsPage } from '@/features/ai/PromptsPage';
import { AttendancePage } from '@/features/attendance/AttendancePage';
import { MyAttendancePage } from '@/features/attendance/MyAttendancePage';
import { LeadDetailPage } from '@/features/leads/LeadDetailPage';
import { EmployeeProgressPage, MyHistoryPage, TeamProgressPage } from '@/features/leads/ProgressPages';
import { RevenuePage } from '@/features/leads/RevenuePage';
import { AcademyPage } from '@/features/training/AcademyPage';
import { MyTrainingPage } from '@/features/training/MyTrainingPage';
import { LeadStatusesPage } from '@/features/leads/LeadStatusesPage';
import { AssignPage } from '@/features/tasks/AssignPage';
import { EmployeeTasksPage } from '@/features/tasks/EmployeeTasksPage';
import { TaskTypesPage } from '@/features/tasks/TaskTypesPage';
import { IncentivesPage } from '@/features/sales/IncentivesPage';
import { ProfitPage } from '@/features/sales/ProfitPage';
import { SalesPage } from '@/features/sales/SalesPage';
import { ServicesPage } from '@/features/sales/ServicesPage';
import { CampaignPage } from '@/features/campaigns/CampaignPage';
import { ClientWorkPage } from '@/features/work/ClientWorkPage';
import { WorkBoardPage } from '@/features/work/WorkBoardPage';
import { WorkCardPage } from '@/features/work/WorkCardPage';
import { TodayPage } from '@/features/leads/TodayPage';
import { LeadsPage } from '@/features/leads/LeadsPage';
import { BillingPage } from '@/features/paypage/BillingPage';
import { PaymentAccountsPage } from '@/features/paypage/PaymentAccountsPage';
import { PublicPayPage } from '@/features/paypage/PublicPayPage';
import { LoginPage } from '@/features/auth/LoginPage';
import { ProtectedRoute } from '@/features/auth/ProtectedRoute';
import { CapabilitiesPage } from '@/features/catalogue/CapabilitiesPage';
import { CatalogueItemCreatePage } from '@/features/catalogue/CatalogueItemCreatePage';
import { CatalogueItemDetailPage } from '@/features/catalogue/CatalogueItemDetailPage';
import { CataloguePage } from '@/features/catalogue/CataloguePage';
import { CustomerCreatePage } from '@/features/customers/CustomerCreatePage';
import { CustomerDetailPage } from '@/features/customers/CustomerDetailPage';
import { CustomersPage } from '@/features/customers/CustomersPage';
import { DashboardPage } from '@/features/dashboard/DashboardPage';
import { OperatingSchedulePage } from '@/features/operating/OperatingSchedulePage';
import { BusinessSettingsPage } from '@/features/settings/BusinessSettingsPage';
import { UiSettingsPage } from '@/features/settings/UiSettingsPage';
import { InvitationAcceptPage }from '@/features/team/InvitationAcceptPage';
import { ProfilePage } from '@/features/profile/ProfilePage';
import { TeamMemberPage } from '@/features/team/TeamMemberPage';
import { NdaPage } from '@/features/team/NdaPage';
import { RolesPage } from '@/features/team/RolesPage';
import { TeamPage } from '@/features/team/TeamPage';
import { OnboardingGate } from '@/features/workspaces/OnboardingGate';
import { WorkspaceEntryPage } from '@/features/workspaces/WorkspaceEntryPage';
import { WorkspaceOnboardingPage } from '@/features/workspaces/WorkspaceOnboardingPage';
import { WorkspaceSelectorPage } from '@/features/workspaces/WorkspaceSelectorPage';

// Where an address for an unreleased screen leads.
const backToDashboard = <Navigate to=".." relative="path" replace />;

export function AppRouter() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/invitations/accept" element={<InvitationAcceptPage />} />
      <Route path="/pay/:token" element={<PublicPayPage />} />
      <Route element={<ProtectedRoute />}>
        <Route element={<OnboardingGate />}>
          <Route element={<AppLayout />}>
            <Route path="/" element={<WorkspaceEntryPage />} />
            <Route path="/onboarding" element={<WorkspaceOnboardingPage />} />
            <Route path="/workspaces" element={<WorkspaceSelectorPage />} />
            <Route path="/workspaces/:tenantId" element={<DashboardPage />} />
            <Route path="/workspaces/:tenantId/customers" element={<CustomersPage />} />
            <Route path="/workspaces/:tenantId/customers/new" element={<CustomerCreatePage />} />
            <Route path="/workspaces/:tenantId/customers/:customerId" element={<CustomerDetailPage />} />
            <Route path="/workspaces/:tenantId/capabilities" element={featureFlags.capabilities ? <CapabilitiesPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/catalogue" element={<CataloguePage />} />
            <Route path="/workspaces/:tenantId/catalogue/new" element={<CatalogueItemCreatePage />} />
            <Route path="/workspaces/:tenantId/catalogue/:itemId" element={<CatalogueItemDetailPage />} />
            <Route path="/workspaces/:tenantId/operating-schedule" element={featureFlags.operatingSchedule ? <OperatingSchedulePage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/attendance" element={<AttendancePage />} />
            <Route path="/workspaces/:tenantId/my-attendance" element={<MyAttendancePage />} />
            <Route path="/workspaces/:tenantId/leads" element={featureFlags.leads ? <LeadsPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/assign" element={featureFlags.leads ? <AssignPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/assign/:membershipId" element={featureFlags.leads ? <EmployeeTasksPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/task-types" element={featureFlags.leads ? <TaskTypesPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/work" element={featureFlags.leads ? <WorkBoardPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/work/:workId" element={featureFlags.leads ? <WorkCardPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/ai" element={featureFlags.leads ? <AiListPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/ai/:workId" element={featureFlags.leads ? <AiWorkPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/prompts" element={featureFlags.leads ? <PromptsPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/sales" element={featureFlags.leads ? <SalesPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/incentives" element={featureFlags.leads ? <IncentivesPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/profit" element={featureFlags.leads ? <ProfitPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/services" element={featureFlags.leads ? <ServicesPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/lead-statuses" element={featureFlags.leads ? <LeadStatusesPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/leads/:leadId" element={featureFlags.leads ? <LeadDetailPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/leads/:leadId/work" element={featureFlags.leads ? <ClientWorkPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/campaigns/:stepId" element={featureFlags.leads ? <CampaignPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/today" element={featureFlags.leads ? <TodayPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/progress" element={featureFlags.leads ? <TeamProgressPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/progress/:membershipId" element={featureFlags.leads ? <EmployeeProgressPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/history" element={featureFlags.leads ? <MyHistoryPage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/revenue" element={featureFlags.leads ? <RevenuePage /> : backToDashboard} />
            <Route path="/workspaces/:tenantId/billing" element={<BillingPage />} />
            <Route path="/workspaces/:tenantId/payment-accounts" element={<PaymentAccountsPage />} />
            <Route path="/workspaces/:tenantId/profile" element={<ProfilePage />} />
            <Route path="/workspaces/:tenantId/team" element={<TeamPage />} />
            <Route path="/workspaces/:tenantId/roles" element={<RolesPage />} />
            <Route path="/workspaces/:tenantId/nda" element={<NdaPage />} />
            <Route path="/workspaces/:tenantId/training" element={<MyTrainingPage />} />
            <Route path="/workspaces/:tenantId/academy" element={<AcademyPage />} />
            <Route path="/workspaces/:tenantId/team/:membershipId" element={<TeamMemberPage />} />
            <Route path="/workspaces/:tenantId/settings" element={<BusinessSettingsPage />} />
            <Route path="/workspaces/:tenantId/ui-settings" element={<UiSettingsPage />} />
          </Route>
        </Route>
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
