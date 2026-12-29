import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, Check } from 'lucide-react';
import { QRCodeSVG } from 'qrcode.react';
import { useState } from 'react';
import { useParams, useSearchParams } from 'react-router-dom';
import { formatRupees } from '@/features/leads/revenue-api';
import {
  publicPayPageQueryOptions,
  upiLink,
  type Plan,
  type PublicPayPage as Page,
} from '@/features/paypage/paypage-api';
import { getErrorMessage } from '@/lib/errors';
import { cn } from '@/lib/utils';

/** What a customer opens from an employee's link. No sign-in. */
export function PublicPayPage() {
  const { token = '' } = useParams<{ token: string }>();
  const [params, setParams] = useSearchParams();
  const query = useQuery(publicPayPageQueryOptions(token));
  const page = query.data;
  const chosen = page?.plans.find((plan) => plan.id === params.get('plan'));

  return (
    <main className="min-h-screen bg-neutral-900 px-4 py-10 text-neutral-100 md:py-16">
      {!page ? (
        <p role={query.isError ? 'alert' : 'status'} className="text-center text-neutral-400">
          {query.isError
            ? getErrorMessage(query.error, 'This payment link is not available.')
            : 'Loading...'}
        </p>
      ) : chosen ? (
        <Pay page={page} plan={chosen} onBack={() => setParams({})} />
      ) : (
        <Plans page={page} onChoose={(id) => setParams({ plan: id })} />
      )}
    </main>
  );
}

function Plans({ page, onChoose }: { page: Page; onChoose: (planId: string) => void }) {
  return (
    <div className="mx-auto max-w-5xl space-y-10">
      <header className="space-y-2 text-center">
        <p className="text-sm text-neutral-400">{page.businessName}</p>
        <h1 className="font-serif text-3xl md:text-4xl">Choose your plan</h1>
      </header>
      {page.plans.length === 0 && (
        <p className="text-center text-neutral-400">No plans are available yet.</p>
      )}
      <div className="flex flex-wrap justify-center gap-6">
        {page.plans.map((plan, index) => (
          <section
            key={plan.id}
            className="flex w-full max-w-sm flex-col rounded-2xl border border-neutral-700/60 bg-neutral-800/60"
          >
            <div className="flex flex-1 flex-col gap-4 p-8">
              {plan.name && <h2 className="text-xl font-semibold">{plan.name}</h2>}
              <p className="text-4xl font-semibold tracking-tight">{formatRupees(plan.amount)}</p>
              <button
                type="button"
                onClick={() => onChoose(plan.id)}
                className={cn(
                  'mt-auto h-12 rounded-lg font-medium transition-colors',
                  // The last plan is the one drawn to the eye.
                  index === page.plans.length - 1
                    ? 'bg-neutral-100 text-neutral-900 hover:bg-white'
                    : 'bg-neutral-700 hover:bg-neutral-600',
                )}
              >
                {plan.buttonLabel ?? 'Pay now'}
              </button>
            </div>
            {plan.features.length > 0 && (
              <ul className="space-y-2 border-t border-neutral-700/60 p-8 text-sm text-neutral-300">
                {plan.features.map((feature, i) => (
                  <li key={`${feature}-${i}`} className="flex gap-3">
                    <Check className="h-5 w-5 shrink-0" aria-hidden="true" />
                    {feature}
                  </li>
                ))}
              </ul>
            )}
          </section>
        ))}
      </div>
    </div>
  );
}

function Pay({ page, plan, onBack }: { page: Page; plan: Plan; onBack: () => void }) {
  const [copied, setCopied] = useState(false);
  const link = upiLink(page, plan);

  return (
    <div className="mx-auto max-w-sm space-y-6 text-center">
      <button
        type="button"
        onClick={onBack}
        className="flex items-center gap-2 text-sm text-neutral-400 hover:text-neutral-100"
      >
        <ArrowLeft className="h-4 w-4" aria-hidden="true" />
        All plans
      </button>
      <header className="space-y-1">
        <p className="text-sm text-neutral-400">
          Pay {page.payeeName}
          {plan.name && ` for ${plan.name}`}
        </p>
        <h1 className="text-4xl font-semibold">{formatRupees(plan.amount)}</h1>
      </header>
      <div className="mx-auto w-fit rounded-2xl bg-white p-4">
        <QRCodeSVG value={link} size={224} title="UPI payment QR code" />
      </div>
      <p className="text-sm text-neutral-400">Scan with any UPI app</p>
      <a
        href={link}
        className="flex h-12 items-center justify-center rounded-lg bg-neutral-100 font-medium text-neutral-900 md:hidden"
      >
        Open payment app
      </a>
      <div className="space-y-2 rounded-xl border border-neutral-700 p-4 text-sm">
        <p className="text-neutral-400">Or pay to this UPI ID</p>
        <p className="break-all font-medium">{page.upiId}</p>
        <button
          type="button"
          onClick={() => void navigator.clipboard.writeText(page.upiId).then(() => setCopied(true))}
          className="underline underline-offset-4"
        >
          {copied ? 'Copied' : 'Copy'}
        </button>
      </div>
      <p className="text-xs text-neutral-500">
        Before paying, check that your app shows the name you expect.
      </p>
    </div>
  );
}
