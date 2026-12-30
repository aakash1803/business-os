import { useQuery } from '@tanstack/react-query';
import { ArrowLeft } from 'lucide-react';
import { useState, type FormEvent, type ReactNode } from 'react';
import { useParams, useSearchParams } from 'react-router-dom';
import { PageHeader } from '@/components/layout/PageHeader';
import { Button } from '@/components/ui/button';
import { TABLE } from '@/components/ui/data-table';
import { Tabs } from '@/components/ui/tabs';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { formatRupees } from '@/features/leads/revenue-api';
import {
  myPayLinkQueryOptions,
  payLink,
  type Plan,
} from '@/features/paypage/paypage-api';
import { CopyLink } from '@/features/paypage/CopyLink';
import { usePaySettings, type Save } from '@/features/paypage/use-pay-settings';
import { GstSetting, PlanBreakdown } from '@/features/sales/PlanBreakdown';
import { getErrorMessage } from '@/lib/errors';
import { featureFlags } from '@/lib/features';

const INPUT = 'w-full rounded-md border border-input bg-background px-3 py-2 text-sm';

/** The owner sets up plans; an employee copies their link. */
export function BillingPage() {
  const { tenantId } = useParams<{ tenantId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading billing..."
      errorTitle="Unable to load billing"
    >
      {(context, { userSub }) =>
        context.role === 'OWNER' ? (
          <OwnerBilling tenantId={context.tenantId} userSub={userSub} />
        ) : (
          <MyLink tenantId={context.tenantId} userSub={userSub} />
        )
      }
    </TenantWorkspaceBoundary>
  );
}

function MyLink({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const query = useQuery(myPayLinkQueryOptions(userSub, tenantId));
  const token = query.data?.token;

  return (
    <div className="space-y-6">
      <PageHeader title="Billing" subtitle="Send this link to a customer who is ready to pay." />
      <Card>
        <CardContent className="space-y-3 p-6">
          {query.isError ? (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(query.error, 'Unable to load your link.')}
            </p>
          ) : !query.data ? (
            <p role="status" className="text-sm text-muted-foreground">
              Loading...
            </p>
          ) : token ? (
            <>
              <p className="text-sm text-muted-foreground">
                Money goes to: <strong>{query.data.accountName}</strong>
              </p>
              <p className="break-all rounded-md bg-muted p-3 text-sm">{payLink(token)}</p>
              <CopyLink token={token} />
              <p className="text-sm text-muted-foreground">
                After the customer pays, open the lead and tap Client paid.
              </p>
            </>
          ) : (
            <p className="text-sm text-muted-foreground">
              You have no payment link yet. Ask the owner to give you an account.
            </p>
          )}
        </CardContent>
      </Card>
    </div>
  );
}

const NEW_PLAN = 'new';

/** A table of plans; one plan opens on its own, and the address remembers which. */
function OwnerBilling({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const [params, setParams] = useSearchParams();
  const { data, error, busy, save } = usePaySettings(tenantId, userSub);
  const open = params.get('plan');
  const tab = params.get('tab') === 'details' ? 'details' : 'services';
  const plan = data?.plans.find((candidate) => candidate.id === open) ?? null;
  const adding = open === NEW_PLAN;
  const list = () => setParams({});

  return (
    <div className="mx-auto max-w-4xl space-y-4">
      {error != null && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(error, 'Something went wrong.')}
        </p>
      )}
      {!data ? null : plan || adding ? (
        <>
          <Button type="button" size="sm" variant="ghost" onClick={list}>
            <ArrowLeft className="h-4 w-4" aria-hidden="true" />
            All plans
          </Button>
          <h1 className="text-2xl font-bold tracking-tight">
            {plan ? `${plan.name || 'Plan'} · ${formatRupees(plan.amount)}` : 'New plan'}
          </h1>
          {plan && featureFlags.leads && (
            <Tabs
              label="Plan"
              selected={tab}
              onSelect={(id) => setParams({ plan: plan.id, tab: id }, { replace: true })}
              tabs={[
                { id: 'services', label: 'Services and costs' },
                { id: 'details', label: 'Name and price' },
              ]}
            />
          )}
          {plan && featureFlags.leads && tab === 'services' ? (
            <PlanBreakdown key={plan.id} tenantId={tenantId} userSub={userSub} planId={plan.id} />
          ) : (
            <PlanForm
              key={plan?.id ?? NEW_PLAN}
              plan={plan}
              save={save}
              busy={busy}
              onAdded={list}
              onRemoved={list}
            />
          )}
        </>
      ) : (
        <>
          <PageHeader
            title="Billing"
            subtitle="The plans you sell."
            action={
              <Button type="button" onClick={() => setParams({ plan: NEW_PLAN })}>
                Add plan
              </Button>
            }
          />
          {data.plans.length === 0 ? (
            <p className="text-sm text-muted-foreground">No plans yet.</p>
          ) : (
            <div className={TABLE.wrap}>
              <table className={TABLE.table}>
                <thead className={TABLE.head}>
                  <tr>
                    <th className={TABLE.th}>Plan</th>
                    <th className={`${TABLE.th} text-right`}>Price</th>
                    <th className={`${TABLE.th} text-right`}>
                      <span className="sr-only">Open</span>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {data.plans.map((each) => (
                    <tr key={each.id} className={TABLE.row}>
                      <td className={`${TABLE.td} font-semibold`}>{each.name || 'Plan'}</td>
                      <td className={`${TABLE.td} text-right tabular-nums`}>
                        {formatRupees(each.amount)}
                      </td>
                      <td className={`${TABLE.td} text-right`}>
                        <Button
                          type="button"
                          size="sm"
                          variant="outline"
                          aria-label={`View ${each.name || 'plan'}`}
                          onClick={() => setParams({ plan: each.id })}
                        >
                          View
                        </Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {featureFlags.leads && <GstSetting tenantId={tenantId} userSub={userSub} />}
        </>
      )}
    </div>
  );
}

function Section({ title, note, children }: { title: string; note: string; children: ReactNode }) {
  return (
    <Card>
      <CardHeader className="space-y-1.5">
        <CardTitle className="text-lg">{title}</CardTitle>
        <CardDescription>{note}</CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">{children}</CardContent>
    </Card>
  );
}

function PlanForm({
  plan,
  save,
  busy,
  onAdded,
  onRemoved,
}: {
  plan: Plan | null;
  save: Save;
  busy: boolean;
  onAdded: () => void;
  onRemoved: () => void;
}) {
  const [form, setForm] = useState({
    name: plan?.name ?? '',
    amount: plan ? String(plan.amount) : '',
    features: plan?.features.join('\n') ?? '',
    buttonLabel: plan?.buttonLabel ?? '',
  });

  async function submit(event: FormEvent) {
    event.preventDefault();
    const saved = await save(plan ? `/plans/${plan.id}` : '/plans', plan ? 'PUT' : 'POST', {
      name: form.name,
      amount: Number(form.amount),
      features: form.features.split('\n').filter((line) => line.trim()),
      buttonLabel: form.buttonLabel,
    });
    if (saved && !plan) {
      onAdded();
    }
  }

  return (
    <Section title="Plan" note="Every employee's link shows these plans.">
      <form onSubmit={(event) => void submit(event)} className="space-y-3">
        <input
          aria-label="Plan name"
          placeholder="Plan name (optional)"
          maxLength={100}
          value={form.name}
          onChange={(e) => setForm({ ...form, name: e.target.value })}
          className={INPUT}
        />
        <input
          aria-label="Amount"
          placeholder="Amount (₹)"
          type="number"
          min="1"
          step="0.01"
          required
          value={form.amount}
          onChange={(e) => setForm({ ...form, amount: e.target.value })}
          className={INPUT}
        />
        <input
          aria-label="Button text"
          placeholder="Button text (default: Pay now)"
          maxLength={60}
          value={form.buttonLabel}
          onChange={(e) => setForm({ ...form, buttonLabel: e.target.value })}
          className={INPUT}
        />
        <textarea
          aria-label="Included features"
          placeholder="Included features, one per line"
          rows={4}
          value={form.features}
          onChange={(e) => setForm({ ...form, features: e.target.value })}
          className={INPUT}
        />
        <div className="flex gap-2">
          <Button type="submit" disabled={busy}>
            {plan ? 'Save plan' : 'Add plan'}
          </Button>
          {plan && (
            <Button
              type="button"
              variant="ghost"
              disabled={busy}
              onClick={() => {
                if (window.confirm('Remove this plan from every link?')) {
                  void save(`/plans/${plan.id}`, 'DELETE').then((removed) => {
                    if (removed) {
                      onRemoved();
                    }
                  });
                }
              }}
            >
              Remove plan
            </Button>
          )}
        </div>
      </form>
    </Section>
  );
}
