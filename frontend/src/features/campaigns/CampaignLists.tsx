import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { TABLE } from '@/components/ui/data-table';
import {
  allCampaignsQueryOptions,
  myCampaignsQueryOptions,
  statusLabel,
} from '@/features/campaigns/campaign-api';
import { formatRupees } from '@/features/leads/revenue-api';

interface ListProps {
  tenantId: string;
  userSub: string | undefined;
}

/** The campaigns this person has been given and not finished. */
export function MyCampaigns({ tenantId, userSub }: ListProps) {
  const campaigns = useQuery(myCampaignsQueryOptions(userSub, tenantId)).data;
  if (!campaigns?.length) {
    return null;
  }
  return (
    <section className="space-y-3" aria-label="My campaigns">
      <h2 className="text-lg font-semibold">My campaigns</h2>
      <ul className="grid gap-3 xl:grid-cols-2">
        {campaigns.map((campaign) => (
          <li key={campaign.stepId}>
            <Link
              to={`/workspaces/${tenantId}/campaigns/${campaign.stepId}`}
              className="flex items-center justify-between gap-3 rounded-lg border px-4 py-3 text-sm hover:bg-muted"
            >
              <span>
                <span className="block font-semibold">{campaign.client}</span>
                <span className="text-muted-foreground">
                  {campaign.title} · {campaign.plan}
                </span>
              </span>
              <span className="shrink-0 text-muted-foreground">
                {statusLabel(campaign.status)}
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  );
}

/** Where every campaign stands. */
export function CampaignTracking({ tenantId, userSub }: ListProps) {
  const campaigns = useQuery(allCampaignsQueryOptions(userSub, tenantId)).data;
  if (!campaigns?.length) {
    return null;
  }
  return (
    <section className="space-y-3">
      <h2 className="text-lg font-semibold">Campaigns</h2>
      <div className={TABLE.wrap}>
        <table className={TABLE.table}>
          <thead className={TABLE.head}>
            <tr>
              <th className={TABLE.th}>Client</th>
              <th className={TABLE.th}>Plan</th>
              <th className={TABLE.th}>Run by</th>
              <th className={TABLE.th}>Status</th>
              <th className={`${TABLE.th} text-right`}>Spent / budget</th>
            </tr>
          </thead>
          <tbody>
            {campaigns.map((campaign) => (
              <tr key={campaign.stepId} className={TABLE.row}>
                <td className={TABLE.td}>
                  <Link
                    to={`/workspaces/${tenantId}/campaigns/${campaign.stepId}`}
                    className="font-semibold text-primary underline-offset-4 hover:underline"
                  >
                    {campaign.client}
                  </Link>
                </td>
                <td className={TABLE.td}>{campaign.plan}</td>
                <td className={TABLE.td}>{campaign.assignee ?? 'Not given out'}</td>
                <td className={TABLE.td}>{statusLabel(campaign.status)}</td>
                <td className={`${TABLE.td} text-right tabular-nums`}>
                  {campaign.spent == null ? '—' : formatRupees(campaign.spent)}
                  {' / '}
                  {campaign.budget == null ? '—' : formatRupees(campaign.budget)}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}
