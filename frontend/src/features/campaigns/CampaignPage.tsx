import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft } from 'lucide-react';
import { useNavigate, useParams } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import {
  addEntry,
  CAMPAIGN_STATUSES,
  campaignKeys,
  campaignQueryOptions,
  statusLabel,
  type Campaign,
  type CampaignStatus,
} from '@/features/campaigns/campaign-api';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { formatRupees } from '@/features/leads/revenue-api';
import { salesKeys } from '@/features/sales/sales-api';
import { CopyButton, FolderBar, SavedFile } from '@/features/work/folder';
import { useFolder } from '@/features/work/use-folder';
import { saveFile, type Folder } from '@/features/work/work-folder';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'w-full rounded-md border border-input bg-background px-3 py-2 text-sm';

const when = (instant: string) =>
  new Date(instant).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' });

export function CampaignPage() {
  const { tenantId, stepId = '' } = useParams<{ tenantId: string; stepId: string }>();
  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading campaign..."
      errorTitle="Unable to load this campaign"
    >
      {(context, { userSub }) => (
        <CampaignView
          key={stepId}
          tenantId={context.tenantId}
          stepId={stepId}
          userSub={userSub}
        />
      )}
    </TenantWorkspaceBoundary>
  );
}

function CampaignView({
  tenantId,
  stepId,
  userSub,
}: {
  tenantId: string;
  stepId: string;
  userSub: string | undefined;
}) {
  const navigate = useNavigate();
  const query = useQuery(campaignQueryOptions(userSub, tenantId, stepId));
  const campaign = query.data;
  const files = useFolder();

  return (
    <div className="mx-auto max-w-4xl space-y-4">
      <button
        type="button"
        onClick={() => navigate(-1)}
        className="inline-flex items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"
      >
        <ArrowLeft className="h-4 w-4" aria-hidden="true" />
        Back
      </button>
      {query.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(query.error, 'Unable to load this campaign.')}
        </p>
      )}
      {!campaign ? (
        !query.isError && (
          <p role="status" className="text-sm text-muted-foreground">
            Loading...
          </p>
        )
      ) : (
        <>
          <Summary campaign={campaign} />
          <FolderBar files={files} />
          <Materials campaign={campaign} folder={files.folder} />
          <Progress tenantId={tenantId} userSub={userSub} campaign={campaign} />
        </>
      )}
    </div>
  );
}

function Summary({ campaign }: { campaign: Campaign }) {
  const { summary } = campaign;
  const facts: [string, string][] = [
    ['Phone', summary.phone],
    ['Plan', summary.plan],
    ['Ad budget', summary.budget == null ? 'Ask the owner' : formatRupees(summary.budget)],
    ['Run by', summary.assignee ?? 'Not given out yet'],
    ['Status', statusLabel(summary.status)],
    ['Spent so far', summary.spent == null ? '—' : formatRupees(summary.spent)],
  ];
  return (
    <div className="space-y-2">
      <h1 className="text-2xl font-bold tracking-tight text-slate-900">
        {summary.title} · {summary.client}
      </h1>
      {campaign.instructions && (
        <p className="text-sm text-muted-foreground">{campaign.instructions}</p>
      )}
      <dl className="grid grid-cols-2 gap-3 rounded-lg border p-4 text-sm sm:grid-cols-3">
        {facts.map(([label, value]) => (
          <div key={label}>
            <dt className="text-xs text-muted-foreground">{label}</dt>
            <dd className="font-medium">{value}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}

function Materials({ campaign, folder }: { campaign: Campaign; folder: Folder | null }) {
  // Looks for the files again after one is saved.
  const [saved, setSaved] = useState(0);
  const [failed, setFailed] = useState(false);
  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">What to send</CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {campaign.materials.length === 0 && (
          <p className="text-sm text-muted-foreground">Nothing was made for this client yet.</p>
        )}
        {failed && (
          <p role="alert" className="text-sm text-destructive">
            The file could not be saved into the folder.
          </p>
        )}
        {campaign.materials.map((material, index) => (
          <div key={index} className="space-y-2 border-b pb-4 text-sm last:border-b-0 last:pb-0">
            <strong>{material.title}</strong>
            {material.content != null && (
              <>
                <p className="whitespace-pre-wrap break-words">{material.content}</p>
                <CopyButton text={material.content} label="Copy" />
              </>
            )}
            {material.fileName != null && (
              <>
                <SavedFile key={saved} type={material.type} version={material} folder={folder} />
                {folder && (
                  <label className="block space-y-1 text-xs text-muted-foreground">
                    Received this file? Choose it to save it into your folder under that name.
                    <input
                      type="file"
                      className="block text-sm"
                      onChange={(event) => {
                        const file = event.target.files?.[0];
                        event.target.value = '';
                        if (file) {
                          setFailed(false);
                          saveFile(folder, material.fileName!, file).then(
                            () => setSaved((count) => count + 1),
                            () => setFailed(true),
                          );
                        }
                      }}
                    />
                  </label>
                )}
              </>
            )}
          </div>
        ))}
      </CardContent>
    </Card>
  );
}

function Progress({
  tenantId,
  userSub,
  campaign,
}: {
  tenantId: string;
  userSub: string | undefined;
  campaign: Campaign;
}) {
  const queryClient = useQueryClient();
  const [status, setStatus] = useState<CampaignStatus>(campaign.summary.status ?? 'RUNNING');
  const [spent, setSpent] = useState('');
  const [results, setResults] = useState('');
  const [feedback, setFeedback] = useState('');
  const save = useMutation({
    mutationFn: () =>
      addEntry(tenantId, campaign.summary.stepId, {
        status,
        spent: spent === '' ? null : Number(spent),
        results,
        feedback,
      }),
    onSuccess: () => {
      setSpent('');
      setResults('');
      setFeedback('');
    },
    onSettled: () =>
      Promise.all(
        [campaignKeys, salesKeys].map((keys) =>
          queryClient.invalidateQueries({ queryKey: keys.all(userSub, tenantId) }),
        ),
      ),
  });

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">Progress and feedback</CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {campaign.canUpdate && (
          <form
            className="space-y-3"
            onSubmit={(event) => {
              event.preventDefault();
              save.mutate();
            }}
          >
            <div className="grid gap-3 sm:grid-cols-2">
              <label className="block space-y-1 text-sm font-medium">
                Status
                <select
                  value={status}
                  onChange={(event) => setStatus(event.target.value as CampaignStatus)}
                  className={INPUT}
                >
                  {CAMPAIGN_STATUSES.map((option) => (
                    <option key={option} value={option}>
                      {statusLabel(option)}
                    </option>
                  ))}
                </select>
              </label>
              <label className="block space-y-1 text-sm font-medium">
                Total spent so far (₹)
                <input
                  type="number"
                  min="0"
                  step="0.01"
                  value={spent}
                  onChange={(event) => setSpent(event.target.value)}
                  className={INPUT}
                />
              </label>
            </div>
            <label className="block space-y-1 text-sm font-medium">
              Results (reach, enquiries)
              <textarea
                rows={2}
                maxLength={2000}
                value={results}
                onChange={(event) => setResults(event.target.value)}
                className={INPUT}
              />
            </label>
            <label className="block space-y-1 text-sm font-medium">
              Client feedback
              <textarea
                rows={2}
                maxLength={2000}
                value={feedback}
                onChange={(event) => setFeedback(event.target.value)}
                className={INPUT}
              />
            </label>
            <Button type="submit" disabled={save.isPending}>
              {save.isPending ? 'Saving...' : 'Save update'}
            </Button>
            {save.isError && (
              <p role="alert" className="text-sm text-destructive">
                {getErrorMessage(save.error, 'Unable to save this.')}
              </p>
            )}
          </form>
        )}
        {campaign.entries.length === 0 ? (
          <p className="text-sm text-muted-foreground">No updates yet.</p>
        ) : (
          <ul className="divide-y rounded-md border">
            {campaign.entries.map((entry, index) => (
              <li key={index} className="space-y-1 p-3 text-sm">
                <div className="flex flex-wrap gap-2 text-xs text-muted-foreground">
                  <strong className="text-foreground">{statusLabel(entry.status)}</strong>
                  {entry.spent != null && <span>spent {formatRupees(entry.spent)}</span>}
                  <span>
                    {when(entry.at)}
                    {entry.by && ` · ${entry.by}`}
                  </span>
                </div>
                {entry.results && <p className="whitespace-pre-wrap">{entry.results}</p>}
                {entry.feedback && (
                  <p className="whitespace-pre-wrap">Feedback: {entry.feedback}</p>
                )}
              </li>
            ))}
          </ul>
        )}
      </CardContent>
    </Card>
  );
}
