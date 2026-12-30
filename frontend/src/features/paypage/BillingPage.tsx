import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Copy, ExternalLink } from 'lucide-react';
import { useState, type FormEvent, type ReactNode } from 'react';
import { useParams } from 'react-router-dom';
import { PageHero } from '@/components/layout/PageHero';
import { Button, buttonVariants } from '@/components/ui/button';
import { Tabs } from '@/components/ui/tabs';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { formatRupees } from '@/features/leads/revenue-api';
import {
  myPayLinkQueryOptions,
  payKeys,
  payLink,
  payPageSettingsQueryOptions,
  savePayPage,
  type Account,
  type PayPageSettings,
  type Plan,
} from '@/features/paypage/paypage-api';
import { GstSetting, PlanBreakdown } from '@/features/sales/PlanBreakdown';
import { salesKeys } from '@/features/sales/sales-api';
import { getErrorMessage } from '@/lib/errors';
import { featureFlags } from '@/lib/features';

const INPUT = 'w-full rounded-md border border-input bg-background px-3 py-2 text-sm';

type Save = (path: string, method: 'POST' | 'PUT' | 'DELETE', body?: unknown) => Promise<boolean>;

/** The owner sets up accounts and plans; an employee copies their link. */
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

function CopyLink({ token }: { token: string }) {
  const [copied, setCopied] = useState(false);
  return (
    <div className="flex flex-wrap gap-2">
      <Button
        type="button"
        onClick={() =>
          void navigator.clipboard.writeText(payLink(token)).then(() => setCopied(true))
        }
      >
        <Copy className="h-4 w-4" aria-hidden="true" />
        {copied ? 'Copied' : 'Copy link'}
      </Button>
      <a
        href={payLink(token)}
        target="_blank"
        rel="noreferrer"
        className={buttonVariants({ variant: 'outline' })}
      >
        <ExternalLink className="h-4 w-4" aria-hidden="true" />
        Preview
      </a>
    </div>
  );
}

function MyLink({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const query = useQuery(myPayLinkQueryOptions(userSub, tenantId));
  const token = query.data?.token;

  return (
    <div className="space-y-6">
      <PageHero title="Billing" subtitle="Send this link to a customer who is ready to pay." />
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

function OwnerBilling({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const queryClient = useQueryClient();
  const query = useQuery(payPageSettingsQueryOptions(userSub, tenantId));
  const data = query.data;

  const change = useMutation({
    mutationFn: (args: Parameters<Save>) => savePayPage(tenantId, ...args),
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: payKeys.all(userSub, tenantId) }),
        queryClient.invalidateQueries({ queryKey: salesKeys.all(userSub, tenantId) }),
      ]),
  });
  const save: Save = (...args) =>
    change.mutateAsync(args).then(
      () => true,
      () => false,
    );

  return (
    <div className="space-y-6">
      <PageHero
        title="Billing"
        subtitle="Add your UPI accounts and plans, then give each employee an account."
      />
      {(query.isError || change.isError) && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(query.error ?? change.error, 'Something went wrong.')}
        </p>
      )}
      {data && (
        <>
          <Plans
            tenantId={tenantId}
            userSub={userSub}
            plans={data.plans}
            save={save}
            busy={change.isPending}
          />
          <div className="grid items-start gap-6 xl:grid-cols-2">
            <Accounts accounts={data.accounts} save={save} busy={change.isPending} />
            <Employees data={data} save={save} busy={change.isPending} />
          </div>
          <Section title="Recent account changes" note="Check this if money is not arriving.">
            {data.changes.length === 0 ? (
              <p className="text-sm text-muted-foreground">No changes yet.</p>
            ) : (
              <ul className="divide-y text-sm">
                {data.changes.map((entry, i) => (
                  <li key={`${entry.at}-${i}`} className="py-2">
                    <span className="block">{entry.description}</span>
                    <span className="text-xs text-muted-foreground">
                      {new Date(entry.at).toLocaleString('en-IN')}
                      {entry.by && ` · by ${entry.by}`}
                    </span>
                  </li>
                ))}
              </ul>
            )}
          </Section>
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

function RowActions({ onEdit, onRemove }: { onEdit: () => void; onRemove: () => void }) {
  return (
    <span className="flex shrink-0 gap-2">
      <Button type="button" size="sm" variant="outline" onClick={onEdit}>
        Edit
      </Button>
      <Button type="button" size="sm" variant="ghost" onClick={onRemove}>
        Remove
      </Button>
    </span>
  );
}

const NEW_PLAN = 'new';

/** One tab per plan: what the customer sees, then what it delivers and costs. */
function Plans({
  tenantId,
  userSub,
  plans,
  save,
  busy,
}: {
  tenantId: string;
  userSub: string | undefined;
  plans: Plan[];
  save: Save;
  busy: boolean;
}) {
  const [selected, setSelected] = useState<string | null>(null);
  // A new key after adding a plan empties the form.
  const [added, setAdded] = useState(0);
  const current = selected ?? plans[0]?.id ?? NEW_PLAN;
  const plan = plans.find((candidate) => candidate.id === current) ?? null;

  return (
    <div className="space-y-4">
      {featureFlags.leads && <GstSetting tenantId={tenantId} userSub={userSub} />}
      <Tabs
        label="Plans"
        selected={plan?.id ?? NEW_PLAN}
        onSelect={setSelected}
        tabs={[
          ...plans.map((each) => ({
            id: each.id,
            label: [each.name, formatRupees(each.amount)].filter(Boolean).join(' · '),
          })),
          { id: NEW_PLAN, label: '+ Add plan' },
        ]}
      />
      <div className="grid items-start gap-6 xl:grid-cols-2">
        <PlanForm
          key={plan?.id ?? `${NEW_PLAN}-${added}`}
          plan={plan}
          save={save}
          busy={busy}
          onAdded={() => setAdded((count) => count + 1)}
          onRemoved={() => setSelected(null)}
        />
        {plan && featureFlags.leads && (
          <PlanBreakdown key={plan.id} tenantId={tenantId} userSub={userSub} planId={plan.id} />
        )}
      </div>
    </div>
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
function Accounts({ accounts, save, busy }: { accounts: Account[]; save: Save; busy: boolean }) {
  const empty = { id: '', label: '', payeeName: '', upiId: '' };
  const [form, setForm] = useState(empty);

  async function submit(event: FormEvent) {
    event.preventDefault();
    const { id, ...body } = form;
    // A wrong or swapped ID sends money to someone else, so it is read back.
    if (!window.confirm(`Money for "${body.label}" will go to ${body.upiId}. Is that right?`)) {
      return;
    }
    if (await save(id ? `/accounts/${id}` : '/accounts', id ? 'PUT' : 'POST', body)) {
      setForm(empty);
    }
  }

  const field = (key: 'label' | 'payeeName' | 'upiId', placeholder: string) => (
    <input
      aria-label={placeholder}
      placeholder={placeholder}
      required
      value={form[key]}
      onChange={(e) => setForm({ ...form, [key]: e.target.value })}
      className={INPUT}
    />
  );

  return (
    <Section title="Accounts" note="Where the money goes. Only you can change these.">
      <ul className="divide-y">
        {accounts.map((account) => (
          <li key={account.id} className="flex items-center justify-between gap-3 py-3">
            <span className="min-w-0 text-sm">
              <span className="block font-semibold">{account.label}</span>
              <span className="block truncate text-muted-foreground">
                {account.payeeName} · {account.upiId}
              </span>
            </span>
            <RowActions
              onEdit={() => setForm(account)}
              onRemove={() => {
                if (window.confirm(`Remove ${account.label}?`)) {
                  void save(`/accounts/${account.id}`, 'DELETE');
                }
              }}
            />
          </li>
        ))}
      </ul>
      <form onSubmit={(event) => void submit(event)} className="space-y-3">
        {field('label', 'Account name, for you')}
        {field('payeeName', 'Payee name, as the customer should see it')}
        {field('upiId', 'UPI ID, such as name@bank')}
        <div className="flex gap-2">
          <Button type="submit" disabled={busy}>
            {form.id ? 'Save account' : 'Add account'}
          </Button>
          {form.id && (
            <Button type="button" variant="ghost" onClick={() => setForm(empty)}>
              Cancel
            </Button>
          )}
        </div>
      </form>
    </Section>
  );
}

function Employees({ data, save, busy }: { data: PayPageSettings; save: Save; busy: boolean }) {
  return (
    <Section title="Employees" note="Each employee's link collects into the account you pick.">
      {data.employees.length === 0 && (
        <p className="text-sm text-muted-foreground">No employees yet.</p>
      )}
      <ul className="divide-y">
        {data.employees.map((person) => (
          <li key={person.membershipId} className="space-y-2 py-3 text-sm">
            <label className="flex items-center justify-between gap-3">
              <span className="font-semibold">{person.name}</span>
              <select
                value={person.accountId ?? ''}
                disabled={busy}
                onChange={(e) =>
                  void save(`/employees/${person.membershipId}`, 'PUT', {
                    accountId: e.target.value || null,
                  })
                }
                className={`${INPUT} max-w-48`}
              >
                <option value="">No account</option>
                {data.accounts.map((account) => (
                  <option key={account.id} value={account.id}>
                    {account.label}
                  </option>
                ))}
              </select>
            </label>
            {person.token && <CopyLink token={person.token} />}
          </li>
        ))}
      </ul>
    </Section>
  );
}
