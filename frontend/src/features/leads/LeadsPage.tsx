import { useState, type ChangeEvent, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertTriangle, Inbox, Phone, Search, UserPlus, Users } from 'lucide-react';
import { Link, useParams } from 'react-router-dom';
import { PageHeader } from '@/components/layout/PageHeader';
import { Button, buttonVariants } from '@/components/ui/button';
import { initials, shortDay, TABLE } from '@/components/ui/data-table';
import { SERIES } from '@/features/dashboard/colors';
import { dashboardQueryOptions } from '@/features/dashboard/dashboard-api';
import { Kpi, Panel } from '@/features/dashboard/widgets';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { can } from '@/features/workspaces/workspace-state';
import {
  assignLeads,
  generateLists,
  importLeads,
  leadAssigneesQueryOptions,
  leadKeys,
  leadListQueryOptions,
  type LeadFilters,
} from '@/features/leads/lead-api';
import { LeadLimitsCard } from '@/features/leads/LeadLimitsCard';
import { readLeadFile } from '@/features/leads/lead-file';
import { StatusBadge } from '@/features/leads/StatusBadge';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-9 rounded-md border border-input bg-background px-3 text-sm';

/** The owner uploads and assigns leads; an employee sees the ones assigned to them. */
export function LeadsPage() {
  const { tenantId } = useParams<{ tenantId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading leads..."
      errorTitle="Unable to load leads"
    >
      {(context, { userSub }) => (
        <LeadsView
          key={context.tenantId}
          tenantId={context.tenantId}
          userSub={userSub}
          canViewAll={can(context, 'LEADS_VIEW_ALL')}
          canManage={can(context, 'LEADS_MANAGE')}
        />
      )}
    </TenantWorkspaceBoundary>
  );
}

function LeadsView({
  tenantId,
  userSub,
  canViewAll,
  canManage,
}: {
  tenantId: string;
  userSub: string | undefined;
  canViewAll: boolean;
  canManage: boolean;
}) {
  const queryClient = useQueryClient();
  const [filters, setFilters] = useState<LeadFilters>({ assignee: '', search: '', page: 0 });
  const [selected, setSelected] = useState<ReadonlySet<string>>(new Set());
  const [target, setTarget] = useState('');
  const leadsQuery = useQuery(leadListQueryOptions(userSub, tenantId, filters));
  const assignees = useQuery(leadAssigneesQueryOptions(userSub, tenantId, canManage)).data ?? [];
  const leads = leadsQuery.data?.content ?? [];

  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: leadKeys.all(userSub, tenantId) });

  const assignment = useMutation({
    mutationFn: () => assignLeads(tenantId, [...selected], target === 'pool' ? null : target),
    onSuccess: () => {
      setSelected(new Set());
      return refresh();
    },
  });

  function changeFilters(change: Partial<LeadFilters>) {
    setSelected(new Set());
    setFilters((current) => ({ ...current, page: 0, ...change }));
  }

  function toggle(id: string) {
    setSelected((current) => {
      const next = new Set(current);
      if (!next.delete(id)) {
        next.add(id);
      }
      return next;
    });
  }

  const allSelected = leads.length > 0 && leads.every((lead) => selected.has(lead.id));
  const today = new Date().toLocaleDateString('en-CA');

  return (
    <div className="space-y-5">
      {canManage ? (
        <GenerateHeader tenantId={tenantId} onGenerated={refresh} />
      ) : (
        <PageHeader
          title={canViewAll ? 'Leads' : 'My leads'}
          subtitle={canViewAll ? 'Every lead in the business.' : 'Everyone assigned to you.'}
        />
      )}
      {canManage && (
        <LeadCounts
          tenantId={tenantId}
          userSub={userSub}
          assignee={filters.assignee}
          onShow={(assignee) => changeFilters({ assignee, search: '' })}
        />
      )}
      {canViewAll && <Pipeline tenantId={tenantId} userSub={userSub} />}

      <Card>
        <CardContent className="space-y-3 p-5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p className="text-sm font-semibold">
              {leadsQuery.data ? `${leadsQuery.data.totalElements} in this list` : 'Loading...'}
            </p>
            <div className="flex flex-wrap items-center gap-2">
              <span className="relative">
                <Search
                  className="absolute left-2.5 top-2.5 h-4 w-4 text-muted-foreground"
                  aria-hidden="true"
                />
                <input
                  type="search"
                  aria-label="Search by phone number"
                  placeholder="Search by phone number"
                  value={filters.search}
                  onChange={(event) => changeFilters({ search: event.target.value })}
                  className={`${INPUT} w-64 pl-8`}
                />
              </span>
              {canManage && (
                <select
                  aria-label="Show leads of"
                  value={filters.assignee}
                  onChange={(event) => changeFilters({ assignee: event.target.value })}
                  className={INPUT}
                >
                  <option value="">Everyone</option>
                  <option value="pool">Unassigned</option>
                  <option value="review">Needs your review</option>
                  {assignees.map((person) => (
                    <option key={person.membershipId} value={person.membershipId}>
                      {person.name}
                    </option>
                  ))}
                </select>
              )}
            </div>
          </div>
          {canManage && selected.size > 0 && (
            <div className="flex flex-wrap items-center gap-2 rounded-lg border border-primary/30 bg-secondary/60 p-2">
              <span className="text-sm font-medium">{selected.size} selected</span>
              <select
                aria-label="Assign selected leads to"
                value={target}
                onChange={(event) => setTarget(event.target.value)}
                className={INPUT}
              >
                <option value="">Assign to...</option>
                <option value="pool">Unassigned</option>
                {assignees.map((person) => (
                  <option key={person.membershipId} value={person.membershipId}>
                    {person.name}
                  </option>
                ))}
              </select>
              <Button
                type="button"
                size="sm"
                disabled={!target || assignment.isPending}
                onClick={() => assignment.mutate()}
              >
                Assign
              </Button>
            </div>
          )}
          {assignment.isError && (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(assignment.error, 'Unable to assign the leads.')}
            </p>
          )}
          {leadsQuery.isError ? (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(leadsQuery.error, 'Unable to load leads.')}
            </p>
          ) : leadsQuery.data && leads.length === 0 ? (
            <p className="rounded-xl border border-dashed p-8 text-center text-sm text-muted-foreground">
              {canViewAll ? 'No leads to show.' : 'No leads are assigned to you yet.'}
            </p>
          ) : (
            <div className={TABLE.wrap}>
              <table className={TABLE.table}>
                <thead className={TABLE.head}>
                  <tr>
                    {canManage && (
                      <th className="w-10 px-4 py-3">
                        <input
                          type="checkbox"
                          aria-label="Select all on this page"
                          checked={allSelected}
                          onChange={() =>
                            setSelected(
                              allSelected ? new Set() : new Set(leads.map((lead) => lead.id)),
                            )
                          }
                        />
                      </th>
                    )}
                    <th className={TABLE.th}>Lead</th>
                    <th className={TABLE.th}>Status</th>
                    {canViewAll && <th className={TABLE.th}>Assigned to</th>}
                    <th className={TABLE.th}>Follow-up</th>
                    <th className={`${TABLE.th} text-right`}>Details</th>
                  </tr>
                </thead>
                <tbody>
                  {leads.map((lead) => (
                    <tr key={lead.id} className={TABLE.row}>
                      {canManage && (
                        <td className={TABLE.td}>
                          <input
                            type="checkbox"
                            aria-label={`Select ${lead.phone}`}
                            checked={selected.has(lead.id)}
                            onChange={() => toggle(lead.id)}
                          />
                        </td>
                      )}
                      <td className={`${TABLE.td} whitespace-nowrap`}>
                        <span className="flex items-center gap-3">
                          <span
                            aria-hidden="true"
                            className="flex h-9 w-9 items-center justify-center rounded-full bg-secondary text-secondary-foreground"
                          >
                            <Phone className="h-4 w-4" />
                          </span>
                          <span>
                            {lead.status.category === 'DO_NOT_CONTACT' ? (
                              <span className="font-semibold">{lead.phone}</span>
                            ) : (
                              <a
                                href={`tel:${lead.phone}`}
                                className="font-semibold hover:underline"
                              >
                                {lead.phone}
                              </a>
                            )}
                            <span className="block text-xs text-muted-foreground">
                              {lead.source === 'AD_WHATSAPP' ? 'Ad' : 'Upload'} · added{' '}
                              {shortDay(lead.createdAt)}
                            </span>
                          </span>
                        </span>
                      </td>
                      <td className={TABLE.td}>
                        <StatusBadge status={lead.status} />
                      </td>
                      {canViewAll && (
                        <td className={TABLE.td}>
                          {lead.assignedTo ? (
                            <span className="flex items-center gap-2">
                              <span
                                aria-hidden="true"
                                className="flex h-7 w-7 items-center justify-center rounded-full bg-primary text-[11px] font-semibold text-primary-foreground"
                              >
                                {initials(lead.assignedTo)}
                              </span>
                              {lead.assignedTo}
                            </span>
                          ) : (
                            <span className="text-muted-foreground">Unassigned</span>
                          )}
                        </td>
                      )}
                      <td className={`${TABLE.td} whitespace-nowrap`}>
                        {lead.status.category !== 'OPEN' || !lead.nextFollowUpDate ? (
                          <span className="text-muted-foreground">—</span>
                        ) : lead.nextFollowUpDate < today ? (
                          <span className="font-medium text-red-700">
                            Overdue · {shortDay(lead.nextFollowUpDate)}
                          </span>
                        ) : (
                          shortDay(lead.nextFollowUpDate)
                        )}
                      </td>
                      <td className={`${TABLE.td} text-right`}>
                        <Link
                          to={`/workspaces/${tenantId}/leads/${lead.id}`}
                          className={buttonVariants({ variant: 'outline', size: 'sm' })}
                        >
                          Open
                        </Link>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {(leadsQuery.data?.totalPages ?? 0) > 1 && (
            <div className="flex items-center justify-end gap-2 text-sm">
              <Button
                type="button"
                variant="outline"
                size="sm"
                disabled={filters.page === 0}
                onClick={() => changeFilters({ page: filters.page - 1 })}
              >
                Previous
              </Button>
              <span>
                Page {filters.page + 1} of {leadsQuery.data?.totalPages}
              </span>
              <Button
                type="button"
                variant="outline"
                size="sm"
                disabled={filters.page + 1 >= (leadsQuery.data?.totalPages ?? 0)}
                onClick={() => changeFilters({ page: filters.page + 1 })}
              >
                Next
              </Button>
            </div>
          )}
        </CardContent>
      </Card>

      {canManage && (
        <div className="grid items-start gap-5 xl:grid-cols-2">
          <ImportCard tenantId={tenantId} onImported={refresh} />
          <LeadLimitsCard tenantId={tenantId} userSub={userSub} />
        </div>
      )}
    </div>
  );
}

/** A single bar showing where every lead stands. */
function Pipeline({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const leads = useQuery(dashboardQueryOptions(userSub, tenantId)).data?.leads;
  const stages = (leads?.stages ?? [])
    .filter((stage) => stage.count > 0)
    .sort((a, b) => b.count - a.count);
  if (stages.length === 0) {
    return null;
  }
  // As on the dashboard: a seventh status onwards is "Other".
  const shown =
    stages.length > SERIES.length
      ? [
          ...stages.slice(0, SERIES.length - 1),
          {
            name: 'Other',
            count: stages.slice(SERIES.length - 1).reduce((sum, stage) => sum + stage.count, 0),
          },
        ]
      : stages;

  return (
    <Panel title="Where your leads stand">
      <div className="flex h-3 gap-0.5 overflow-hidden rounded-full" aria-hidden="true">
        {shown.map((stage, index) => (
          <span key={stage.name} style={{ flexGrow: stage.count, background: SERIES[index] }} />
        ))}
      </div>
      <ul className="mt-3 flex flex-wrap gap-x-5 gap-y-1 text-sm">
        {shown.map((stage, index) => (
          <li key={stage.name} className="flex items-center gap-2">
            <span className="h-2.5 w-2.5 rounded-sm" style={{ background: SERIES[index] }} />
            {stage.name}
            <span className="font-semibold">{stage.count.toLocaleString('en-IN')}</span>
          </li>
        ))}
      </ul>
    </Panel>
  );
}

/** How many leads there are; tapping a number shows those leads below. */
function LeadCounts({
  tenantId,
  userSub,
  assignee,
  onShow,
}: {
  tenantId: string;
  userSub: string | undefined;
  assignee: string;
  onShow: (assignee: string) => void;
}) {
  const count = (which: string) =>
    leadListQueryOptions(userSub, tenantId, { assignee: which, search: '', page: 0 });
  const all = useQuery(count('')).data?.totalElements;
  const pool = useQuery(count('pool')).data?.totalElements;
  const review = useQuery(count('review')).data?.totalElements;
  const trend = useQuery(dashboardQueryOptions(userSub, tenantId)).data?.leads;

  return (
    <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
      <Kpi
        label="All leads"
        value={all?.toLocaleString('en-IN')}
        icon={Users}
        color={SERIES[0]}
        note="show everyone"
        selected={assignee === ''}
        onClick={() => onShow('')}
      />
      <Kpi
        label="New in 30 days"
        value={trend?.added.toLocaleString('en-IN')}
        icon={UserPlus}
        color={SERIES[1]}
        change={trend ? [trend.added, trend.addedBefore] : undefined}
        note="vs 30 days before"
      />
      <Kpi
        label="Unassigned"
        value={pool?.toLocaleString('en-IN')}
        icon={Inbox}
        color={SERIES[4]}
        note="waiting in the pool"
        selected={assignee === 'pool'}
        onClick={() => onShow('pool')}
      />
      <Kpi
        label="Need review"
        value={review?.toLocaleString('en-IN')}
        icon={AlertTriangle}
        color={SERIES[2]}
        note="decide what happens"
        selected={assignee === 'review'}
        onClick={() => onShow('review')}
      />
    </div>
  );
}

function GenerateHeader({
  tenantId,
  onGenerated,
}: {
  tenantId: string;
  onGenerated: () => void;
}) {
  const generate = useMutation({
    mutationFn: () => generateLists(tenantId),
    onSuccess: onGenerated,
  });

  return (
    <div className="space-y-3">
      <PageHeader
        title="Leads"
        subtitle="Generate shares leads among the employees who have checked in. Press again after more arrive."
        action={
          <Button
            type="button"
            size="lg"
            disabled={generate.isPending}
            onClick={() => generate.mutate()}
          >
            {generate.isPending ? 'Generating...' : 'Generate'}
          </Button>
        }
      />
      {generate.isError && (
        <p role="alert" className="text-sm font-medium text-destructive">
          {getErrorMessage(generate.error, 'Unable to generate the lists.')}
        </p>
      )}
      {generate.data && (
        <p role="status" className="rounded-lg bg-green-50 px-4 py-3 text-sm text-green-800">
          {generate.data.employees.map((person) => `${person.name}: ${person.total}`).join(' · ')}.
          Still unassigned: {generate.data.unassigned}.
        </p>
      )}
    </div>
  );
}

function ImportCard({ tenantId, onImported }: { tenantId: string; onImported: () => void }) {
  const [numbers, setNumbers] = useState('');
  const [fileNote, setFileNote] = useState<{ text: string; failed: boolean } | null>(null);
  const upload = useMutation({
    mutationFn: () => importLeads(tenantId, numbers),
    onSuccess: () => {
      setNumbers('');
      setFileNote(null);
      onImported();
    },
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (numbers.trim() && !upload.isPending) {
      upload.mutate();
    }
  }

  async function handleFile(event: ChangeEvent<HTMLInputElement>) {
    const input = event.target;
    const file = input.files?.[0];
    if (!file) {
      return;
    }
    upload.reset();
    setFileNote(null);
    try {
      const { text, ignored } = await readLeadFile(file);
      setNumbers(text);
      const found = text ? 'Check the numbers below, then click Add leads.' : 'No numbers found.';
      setFileNote(
        ignored > 0
          ? { text: `${found} Cells left out as not phone numbers: ${ignored}.`, failed: false }
          : { text: found, failed: false },
      );
    } catch (error: unknown) {
      setNumbers('');
      setFileNote({ text: getErrorMessage(error, 'Unable to read this file.'), failed: true });
    } finally {
      // Lets the same file be chosen again.
      input.value = '';
    }
  }

  return (
    <Card>
      <CardHeader className="space-y-1.5">
        <CardTitle className="text-lg">Add leads</CardTitle>
        <CardDescription>
          Paste phone numbers, one per line, or choose an Excel or CSV file. Up to 5,000 at a time.
        </CardDescription>
      </CardHeader>
      <CardContent>
        <form onSubmit={handleSubmit} className="space-y-3">
          <textarea
            aria-label="Phone numbers"
            rows={5}
            value={numbers}
            onChange={(event) => {
              upload.reset();
              setNumbers(event.target.value);
            }}
            placeholder={'9876543210\n+91 91234 56780'}
            className="w-full rounded-md border border-input bg-background px-3 py-2 text-sm"
          />
          <div className="flex flex-wrap items-center justify-between gap-2">
            <input
              type="file"
              accept=".xlsx,.csv,.txt,text/csv,text/plain,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
              aria-label="Choose a file of numbers"
              onChange={(event) => void handleFile(event)}
              className="text-sm"
            />
            <Button type="submit" disabled={!numbers.trim() || upload.isPending}>
              {upload.isPending ? 'Adding...' : 'Add leads'}
            </Button>
          </div>
          {fileNote && (
            <p
              role={fileNote.failed ? 'alert' : 'status'}
              className={fileNote.failed ? 'text-sm text-destructive' : 'text-sm'}
            >
              {fileNote.text}
            </p>
          )}
          {upload.isError && (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(upload.error, 'Unable to add the leads.')}
            </p>
          )}
          {upload.data && (
            <p role="status" className="text-sm">
              Added {upload.data.added}. Already there: {upload.data.duplicate}. Not a phone number:{' '}
              {upload.data.invalid}
              {upload.data.invalidNumbers.length > 0 &&
                ` (${upload.data.invalidNumbers.join(', ')})`}
              .
            </p>
          )}
        </form>
      </CardContent>
    </Card>
  );
}
