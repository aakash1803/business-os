import { useState, type ChangeEvent, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertTriangle, Inbox, Users } from 'lucide-react';
import { Link, useParams } from 'react-router-dom';
import { PageHero } from '@/components/layout/PageHero';
import { StatTile } from '@/components/ui/stat-tile';
import { Button } from '@/components/ui/button';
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

  return (
    <div className="space-y-6">
      {canManage ? (
        <>
          <GenerateHero tenantId={tenantId} onGenerated={refresh} />
          <LeadCounts
            tenantId={tenantId}
            userSub={userSub}
            assignee={filters.assignee}
            onShow={(assignee) => changeFilters({ assignee, search: '' })}
          />
          <div className="grid items-start gap-6 xl:grid-cols-2">
            <ImportCard tenantId={tenantId} onImported={refresh} />
            <LeadLimitsCard tenantId={tenantId} userSub={userSub} />
          </div>
        </>
      ) : (
        <PageHero
          title={canViewAll ? 'Leads' : 'My leads'}
          subtitle={canViewAll ? 'Every lead in the business.' : 'Everyone assigned to you.'}
        />
      )}

      <Card>
        <CardHeader className="space-y-3">
          <div className="space-y-1.5">
            <CardTitle className="text-lg">{canViewAll ? 'Leads' : 'My leads'}</CardTitle>
            <CardDescription>
              {leadsQuery.data ? `${leadsQuery.data.totalElements} in this list` : 'Loading...'}
            </CardDescription>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <input
              type="search"
              aria-label="Search by phone number"
              placeholder="Search by phone number"
              value={filters.search}
              onChange={(event) => changeFilters({ search: event.target.value })}
              className={INPUT}
            />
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
          {canManage && selected.size > 0 && (
            <div className="flex flex-wrap items-center gap-2 rounded-lg border bg-secondary/40 p-2">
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
        </CardHeader>
        <CardContent className="space-y-3">
          {leadsQuery.isError ? (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(leadsQuery.error, 'Unable to load leads.')}
            </p>
          ) : leadsQuery.data && leads.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              {canViewAll ? 'No leads to show.' : 'No leads are assigned to you yet.'}
            </p>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b text-muted-foreground">
                  <tr>
                    {canManage && (
                      <th className="w-8 py-2">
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
                    <th className="py-2 pr-4 font-medium">Phone number</th>
                    <th className="py-2 pr-4 font-medium">Status</th>
                    {canViewAll && <th className="py-2 pr-4 font-medium">Assigned to</th>}
                    <th className="py-2 font-medium">Details</th>
                  </tr>
                </thead>
                <tbody className="divide-y">
                  {leads.map((lead) => (
                    <tr key={lead.id}>
                      {canManage && (
                        <td className="py-3">
                          <input
                            type="checkbox"
                            aria-label={`Select ${lead.phone}`}
                            checked={selected.has(lead.id)}
                            onChange={() => toggle(lead.id)}
                          />
                        </td>
                      )}
                      <td className="whitespace-nowrap py-3 pr-4">
                        {lead.status.category === 'DO_NOT_CONTACT' ? (
                          <span className="font-medium">{lead.phone}</span>
                        ) : (
                          <a href={`tel:${lead.phone}`} className="font-medium hover:underline">
                            {lead.phone}
                          </a>
                        )}
                      </td>
                      <td className="py-3 pr-4">
                        <StatusBadge status={lead.status} />
                      </td>
                      {canViewAll && (
                        <td className="py-3 pr-4 text-muted-foreground">
                          {lead.assignedTo ?? 'Unassigned'}
                        </td>
                      )}
                      <td className="py-3">
                        <Link
                          to={`/workspaces/${tenantId}/leads/${lead.id}`}
                          className="font-medium text-primary underline-offset-4 hover:underline"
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
    </div>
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

  return (
    <div className="grid grid-cols-3 gap-3">
      {[
        { which: '', label: 'All leads', value: all, icon: Users, tone: 'indigo' as const },
        { which: 'pool', label: 'Unassigned', value: pool, icon: Inbox, tone: 'sky' as const },
        {
          which: 'review',
          label: 'Need review',
          value: review,
          icon: AlertTriangle,
          tone: 'amber' as const,
        },
      ].map(({ which, ...tile }) => (
        <StatTile
          key={which}
          {...tile}
          selected={assignee === which}
          onClick={() => onShow(which)}
        />
      ))}
    </div>
  );
}

function GenerateHero({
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
    <PageHero
      title="Leads"
      subtitle="Generate shares leads among the employees who have checked in. Press again after more arrive."
      action={
        <Button
          type="button"
          size="lg"
          className="self-start bg-white text-indigo-700 hover:bg-indigo-50 sm:self-auto"
          disabled={generate.isPending}
          onClick={() => generate.mutate()}
        >
          {generate.isPending ? 'Generating...' : 'Generate'}
        </Button>
      }
    >
      {generate.isError && (
        <p role="alert" className="pt-2 text-sm font-medium">
          {getErrorMessage(generate.error, 'Unable to generate the lists.')}
        </p>
      )}
      {generate.data && (
        <p role="status" className="pt-2 text-sm font-medium">
          {generate.data.employees.map((person) => `${person.name}: ${person.total}`).join(' · ')}.
          Still unassigned: {generate.data.unassigned}.
        </p>
      )}
    </PageHero>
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
