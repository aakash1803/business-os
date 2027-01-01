import { featureFlags } from '@/lib/features';
import { can } from '@/features/workspaces/workspace-state';
import type { WorkspaceSummary } from '@/types/workspace';

/**
 * The things set once and rarely changed, shown as tabs of one Setup section. Only the tabs this
 * person may use are returned.
 */
export function setupTabs(workspace: WorkspaceSummary): { label: string; to: string }[] {
  const owner = workspace.role === 'OWNER';
  const tabs = [
    { label: 'Business Settings', path: 'settings', show: owner },
    { label: 'Roles', path: 'roles', show: owner },
    { label: 'UI settings', path: 'ui-settings', show: owner },
    {
      label: 'Lead statuses',
      path: 'lead-statuses',
      show: featureFlags.leads && can(workspace, 'LEADS_MANAGE'),
    },
    {
      label: 'Task types',
      path: 'task-types',
      show: featureFlags.leads && can(workspace, 'TASKS_ASSIGN'),
    },
    { label: 'Services', path: 'services', show: featureFlags.leads && owner },
    { label: 'Prompts', path: 'prompts', show: featureFlags.leads && owner },
    { label: 'Academy', path: 'academy', show: can(workspace, 'TRAINING_MANAGE') },
    { label: 'NDA', path: 'nda', show: owner },
    {
      label: 'Operating Schedule',
      path: 'operating-schedule',
      show: featureFlags.operatingSchedule && owner,
    },
    { label: 'Capabilities', path: 'capabilities', show: featureFlags.capabilities && owner },
  ];
  return tabs
    .filter((tab) => tab.show)
    .map((tab) => ({ label: tab.label, to: `/workspaces/${workspace.tenantId}/${tab.path}` }));
}
