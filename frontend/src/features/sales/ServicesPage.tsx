import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import { formatRupees } from '@/features/leads/revenue-api';
import {
  deleteService,
  profitOf,
  salesKeys,
  saveBreakdown,
  saveService,
  setGst,
  setupQueryOptions,
  type CostLine,
  type SalePlan,
  type Service,
  type Setup,
  type Step,
} from '@/features/sales/sales-api';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-9 rounded-md border border-input bg-background px-3 text-sm';

export function ServicesPage() {
  return (
    <OwnerOnly>
      {(tenantId, userSub) => (
        <ServicesView key={tenantId} tenantId={tenantId} userSub={userSub} />
      )}
    </OwnerOnly>
  );
}

type Run = (action: () => Promise<void>) => void;

function ServicesView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const queryClient = useQueryClient();
  const query = useQuery(setupQueryOptions(userSub, tenantId));
  const data = query.data;
  const [editing, setEditing] = useState<Service | null>(null);
  // A new key after saving empties the form.
  const [saved, setSaved] = useState(0);
  const change = useMutation({
    mutationFn: (action: () => Promise<void>) => action(),
    onSettled: () => queryClient.invalidateQueries({ queryKey: salesKeys.all(userSub, tenantId) }),
  });
  const failed = change.error ?? query.error;

  return (
    <div className="mx-auto max-w-3xl space-y-4">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">Services</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          What you sell, how it is delivered, and where each plan's price goes. Sales already made
          keep what was set when they were sold.
        </p>
      </div>
      {failed != null && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(failed, 'Unable to save this.')}
        </p>
      )}
      {data && (
        <>
          <Gst
            key={data.gstPercent}
            tenantId={tenantId}
            percent={data.gstPercent}
            busy={change.isPending}
            run={change.mutate}
          />
          <ul className="space-y-2">
            {data.services.map((service) => (
              <li
                key={service.id}
                className="flex flex-wrap items-center justify-between gap-2 rounded-lg border px-4 py-3"
              >
                <span className="text-sm">
                  <span className="font-semibold">{service.name}</span>
                  <span className="text-muted-foreground">
                    {' '}
                    · {service.steps.map((step) => step.title).join(' → ') || 'No steps'}
                  </span>
                </span>
                <span className="flex gap-2">
                  <Button
                    type="button"
                    size="sm"
                    variant="outline"
                    onClick={() => setEditing(service)}
                  >
                    Edit
                  </Button>
                  <Button
                    type="button"
                    size="sm"
                    variant="outline"
                    disabled={change.isPending}
                    onClick={() => {
                      if (window.confirm(`Delete "${service.name}"?`)) {
                        setEditing(null);
                        change.mutate(() => deleteService(tenantId, service.id));
                      }
                    }}
                  >
                    Delete
                  </Button>
                </span>
              </li>
            ))}
          </ul>
          <ServiceForm
            key={editing?.id ?? `new-${saved}`}
            service={editing}
            busy={change.isPending}
            onCancel={() => setEditing(null)}
            onSave={(service) =>
              change.mutate(async () => {
                await saveService(tenantId, service, editing?.id);
                setEditing(null);
                setSaved((count) => count + 1);
              })
            }
          />
          <h2 className="pt-2 text-lg font-semibold">Plans</h2>
          {data.plans.length === 0 && (
            <p className="text-sm text-muted-foreground">
              Add plans on{' '}
              <Link to={`/workspaces/${tenantId}/billing`} className="text-primary underline">
                Billing
              </Link>
              , then set their breakdown here.
            </p>
          )}
          {data.plans.map((plan) => (
            <Breakdown
              key={plan.id}
              tenantId={tenantId}
              plan={plan}
              setup={data}
              busy={change.isPending}
              run={change.mutate}
            />
          ))}
        </>
      )}
    </div>
  );
}

function Gst({
  tenantId,
  percent,
  busy,
  run,
}: {
  tenantId: string;
  percent: number;
  busy: boolean;
  run: Run;
}) {
  const [value, setValue] = useState(String(percent));
  return (
    <div className="flex flex-wrap items-center gap-2 text-sm">
      <label className="flex items-center gap-2 font-medium">
        GST included in prices (%)
        <input
          type="number"
          min="0"
          max="50"
          step="0.01"
          value={value}
          onChange={(event) => setValue(event.target.value)}
          className={`${INPUT} w-24`}
        />
      </label>
      {value !== String(percent) && value !== '' && (
        <Button
          type="button"
          size="sm"
          disabled={busy}
          onClick={() => run(() => setGst(tenantId, Number(value)))}
        >
          Save
        </Button>
      )}
      <span className="text-muted-foreground">Use 0 if you are not registered.</span>
    </div>
  );
}

function ServiceForm({
  service,
  busy,
  onSave,
  onCancel,
}: {
  service: Service | null;
  busy: boolean;
  onSave: (service: { name: string; steps: Step[] }) => void;
  onCancel: () => void;
}) {
  const [name, setName] = useState(service?.name ?? '');
  const [steps, setSteps] = useState<Step[]>(service?.steps ?? []);
  const ready = name.trim() !== '' && steps.every((step) => step.title.trim());
  const changeStep = (index: number, change: Partial<Step>) =>
    setSteps(steps.map((step, at) => (at === index ? { ...step, ...change } : step)));

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (ready && !busy) {
      onSave({ name: name.trim(), steps });
    }
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">{service ? 'Edit service' : 'Add a service'}</CardTitle>
      </CardHeader>
      <CardContent>
        <form onSubmit={handleSubmit} className="space-y-3">
          <input
            aria-label="Name of the service"
            placeholder="For example, Advertising"
            maxLength={100}
            value={name}
            onChange={(event) => setName(event.target.value)}
            className={`${INPUT} w-full`}
          />
          <fieldset className="space-y-2">
            <legend className="text-sm font-medium">Delivery steps, in order</legend>
            {steps.map((step, index) => (
              <div key={index} className="flex flex-wrap items-center gap-2">
                <input
                  aria-label={`Title of step ${index + 1}`}
                  placeholder="Step"
                  maxLength={100}
                  value={step.title}
                  onChange={(event) => changeStep(index, { title: event.target.value })}
                  className={INPUT}
                />
                <input
                  aria-label={`Instructions for step ${index + 1}`}
                  placeholder="Instructions (optional)"
                  maxLength={1000}
                  value={step.details ?? ''}
                  onChange={(event) => changeStep(index, { details: event.target.value })}
                  className={`${INPUT} min-w-0 flex-1`}
                />
                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  onClick={() => setSteps(steps.filter((_, at) => at !== index))}
                >
                  Remove
                </Button>
              </div>
            ))}
            <Button
              type="button"
              size="sm"
              variant="outline"
              disabled={steps.length >= 15}
              onClick={() => setSteps([...steps, { title: '', details: '' }])}
            >
              Add step
            </Button>
          </fieldset>
          <div className="flex gap-2">
            <Button type="submit" disabled={!ready || busy}>
              Save service
            </Button>
            {service && (
              <Button type="button" variant="outline" onClick={onCancel}>
                Cancel
              </Button>
            )}
          </div>
        </form>
      </CardContent>
    </Card>
  );
}

function Breakdown({
  tenantId,
  plan,
  setup,
  busy,
  run,
}: {
  tenantId: string;
  plan: SalePlan;
  setup: Setup;
  busy: boolean;
  run: Run;
}) {
  const [serviceId, setServiceId] = useState(plan.serviceId ?? '');
  const [lines, setLines] = useState<CostLine[]>(plan.costLines);
  const money = profitOf(plan.price, setup.gstPercent, lines);
  const changeLine = (index: number, change: Partial<CostLine>) =>
    setLines(lines.map((line, at) => (at === index ? { ...line, ...change } : line)));

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-base">
          {plan.name ?? 'Plan'} · {formatRupees(plan.price)}
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-3">
        <label className="flex flex-wrap items-center gap-2 text-sm font-medium">
          Service
          <select
            value={serviceId}
            onChange={(event) => setServiceId(event.target.value)}
            className={INPUT}
          >
            <option value="">None</option>
            {setup.services.map((service) => (
              <option key={service.id} value={service.id}>
                {service.name}
              </option>
            ))}
          </select>
        </label>
        {lines.map((line, index) => (
          <div key={index} className="flex flex-wrap items-center gap-2">
            <input
              aria-label="Name of the cost"
              placeholder="For example, Google Ads"
              maxLength={100}
              value={line.name}
              onChange={(event) => changeLine(index, { name: event.target.value })}
              className={INPUT}
            />
            <input
              type="number"
              aria-label="Value of the cost"
              min="0"
              step="0.01"
              value={Number.isNaN(line.value) ? '' : line.value}
              onChange={(event) => changeLine(index, { value: event.target.valueAsNumber })}
              className={`${INPUT} w-28`}
            />
            <select
              aria-label="Amount or percentage"
              value={line.kind}
              onChange={(event) =>
                changeLine(index, { kind: event.target.value as CostLine['kind'] })
              }
              className={INPUT}
            >
              <option value="AMOUNT">₹</option>
              <option value="PERCENT">% of price</option>
            </select>
            <label className="flex items-center gap-1.5 text-xs">
              <input
                type="checkbox"
                checked={line.incentive}
                disabled={!line.incentive && lines.some((other) => other.incentive)}
                onChange={(event) => changeLine(index, { incentive: event.target.checked })}
              />
              Seller's incentive
            </label>
            <label className="flex items-center gap-1.5 text-xs">
              <input
                type="checkbox"
                checked={line.visible || line.incentive}
                disabled={line.incentive}
                onChange={(event) => changeLine(index, { visible: event.target.checked })}
              />
              Employees see it
            </label>
            <Button
              type="button"
              size="sm"
              variant="ghost"
              onClick={() => setLines(lines.filter((_, at) => at !== index))}
            >
              Remove
            </Button>
          </div>
        ))}
        <p className="text-sm text-muted-foreground">
          GST {formatRupees(money.gst || 0)} · costs {formatRupees(money.costs || 0)} ·{' '}
          <span className={money.profit < 0 ? 'font-semibold text-destructive' : 'font-semibold'}>
            profit {formatRupees(money.profit || 0)}
          </span>
        </p>
        <div className="flex gap-2">
          <Button
            type="button"
            size="sm"
            variant="outline"
            disabled={lines.length >= 10}
            onClick={() =>
              setLines([
                ...lines,
                { name: '', kind: 'AMOUNT', value: 0, visible: false, incentive: false },
              ])
            }
          >
            Add cost
          </Button>
          <Button
            type="button"
            size="sm"
            disabled={
              busy || lines.some((line) => !line.name.trim() || Number.isNaN(line.value))
            }
            onClick={() =>
              run(() =>
                saveBreakdown(tenantId, plan.id, {
                  serviceId: serviceId || null,
                  costLines: lines,
                }),
              )
            }
          >
            Save breakdown
          </Button>
        </div>
      </CardContent>
    </Card>
  );
}
