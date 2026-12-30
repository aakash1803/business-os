import { useState, type FormEvent } from 'react';
import { useParams, useSearchParams } from 'react-router-dom';
import { PageHeader } from '@/components/layout/PageHeader';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { Tabs } from '@/components/ui/tabs';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import type { Account, PayPageSettings } from '@/features/paypage/paypage-api';
import { CopyLink } from '@/features/paypage/CopyLink';
import { usePaySettings, type Save } from '@/features/paypage/use-pay-settings';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'w-full rounded-md border border-input bg-background px-3 py-2 text-sm';

const TABS = [
  { id: 'accounts', label: 'Accounts' },
  { id: 'links', label: 'Employee links' },
  { id: 'history', label: 'Change history' },
];

/** Where clients' money goes. Only the owner sees or changes this. */
export function PaymentAccountsPage() {
  const { tenantId } = useParams<{ tenantId: string }>();
  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading accounts..."
      errorTitle="Unable to load payment accounts"
    >
      {(context, { userSub }) =>
        context.role === 'OWNER' ? (
          <AccountsView key={context.tenantId} tenantId={context.tenantId} userSub={userSub} />
        ) : (
          <p className="text-sm text-muted-foreground">Only the owner can see this page.</p>
        )
      }
    </TenantWorkspaceBoundary>
  );
}

function AccountsView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const [params, setParams] = useSearchParams();
  const tab = TABS.find((each) => each.id === params.get('tab'))?.id ?? 'accounts';
  const { data, error, busy, save } = usePaySettings(tenantId, userSub);

  return (
    <div className="mx-auto max-w-3xl space-y-4">
      <PageHeader title="Payment accounts" subtitle="Where each employee's payment link sends money." />
      <Tabs
        label="Payment accounts"
        tabs={TABS}
        selected={tab}
        onSelect={(id) => setParams({ tab: id }, { replace: true })}
      />
      {error != null && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(error, 'Something went wrong.')}
        </p>
      )}
      {data && (
        <Card>
          <CardContent className="space-y-4 p-6">
            {tab === 'accounts' && <Accounts accounts={data.accounts} save={save} busy={busy} />}
            {tab === 'links' && <Employees data={data} save={save} busy={busy} />}
            {tab === 'history' && <History data={data} />}
          </CardContent>
        </Card>
      )}
    </div>
  );
}

function Accounts({ accounts, save, busy }: { accounts: Account[]; save: Save; busy: boolean }) {
  const empty = { id: '', label: '', payeeName: '', upiId: '' };
  const [form, setForm] = useState<typeof empty | null>(null);

  async function submit(event: FormEvent) {
    event.preventDefault();
    const { id, ...body } = form!;
    // A wrong or swapped ID sends money to someone else, so it is read back.
    if (!window.confirm(`Money for "${body.label}" will go to ${body.upiId}. Is that right?`)) {
      return;
    }
    if (await save(id ? `/accounts/${id}` : '/accounts', id ? 'PUT' : 'POST', body)) {
      setForm(null);
    }
  }

  const field = (key: 'label' | 'payeeName' | 'upiId', placeholder: string) => (
    <input
      aria-label={placeholder}
      placeholder={placeholder}
      required
      value={form![key]}
      onChange={(e) => setForm({ ...form!, [key]: e.target.value })}
      className={INPUT}
    />
  );

  return (
    <>
      {accounts.length === 0 && <p className="text-sm text-muted-foreground">No accounts yet.</p>}
      <ul className="divide-y">
        {accounts.map((account) => (
          <li key={account.id} className="flex items-center justify-between gap-3 py-3">
            <span className="min-w-0 text-sm">
              <span className="block font-semibold">{account.label}</span>
              <span className="block truncate text-muted-foreground">
                {account.payeeName} · {account.upiId}
              </span>
            </span>
            <span className="flex shrink-0 gap-2">
              <Button type="button" size="sm" variant="outline" onClick={() => setForm(account)}>
                Edit
              </Button>
              <Button
                type="button"
                size="sm"
                variant="ghost"
                onClick={() => {
                  if (window.confirm(`Remove ${account.label}?`)) {
                    void save(`/accounts/${account.id}`, 'DELETE');
                  }
                }}
              >
                Remove
              </Button>
            </span>
          </li>
        ))}
      </ul>
      {form === null ? (
        <Button type="button" onClick={() => setForm(empty)}>
          Add account
        </Button>
      ) : (
        <form onSubmit={(event) => void submit(event)} className="space-y-3">
          {field('label', 'Account name, for you')}
          {field('payeeName', 'Payee name, as the customer should see it')}
          {field('upiId', 'UPI ID, such as name@bank')}
          <div className="flex gap-2">
            <Button type="submit" disabled={busy}>
              {form.id ? 'Save account' : 'Add account'}
            </Button>
            <Button type="button" variant="ghost" onClick={() => setForm(null)}>
              Cancel
            </Button>
          </div>
        </form>
      )}
    </>
  );
}

function Employees({ data, save, busy }: { data: PayPageSettings; save: Save; busy: boolean }) {
  return (
    <>
      {data.employees.length === 0 && (
        <p className="text-sm text-muted-foreground">No employees yet.</p>
      )}
      <ul className="divide-y">
        {data.employees.map((person) => (
          <li
            key={person.membershipId}
            className="flex flex-wrap items-center justify-between gap-3 py-3 text-sm"
          >
            <span className="font-semibold">{person.name}</span>
            <span className="flex flex-wrap items-center gap-2">
              <select
                aria-label={`Account for ${person.name}`}
                value={person.accountId ?? ''}
                disabled={busy}
                onChange={(e) =>
                  void save(`/employees/${person.membershipId}`, 'PUT', {
                    accountId: e.target.value || null,
                  })
                }
                className="h-9 w-44 rounded-md border border-input bg-background px-3 text-sm"
              >
                <option value="">No account</option>
                {data.accounts.map((account) => (
                  <option key={account.id} value={account.id}>
                    {account.label}
                  </option>
                ))}
              </select>
              {person.token && <CopyLink token={person.token} />}
            </span>
          </li>
        ))}
      </ul>
    </>
  );
}

function History({ data }: { data: PayPageSettings }) {
  if (data.changes.length === 0) {
    return <p className="text-sm text-muted-foreground">No changes yet.</p>;
  }
  return (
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
  );
}
