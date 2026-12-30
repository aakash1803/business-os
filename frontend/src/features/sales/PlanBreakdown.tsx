import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  profitOf,
  salesKeys,
  saveBreakdown,
  SERVICE_TYPES,
  setGst,
  setupQueryOptions,
  type CostLine,
  type SalePlan,
  type Service,
  type Setup,
} from '@/features/sales/sales-api';
import { formatRupees } from '@/features/leads/revenue-api';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-9 rounded-md border border-input bg-background px-3 text-sm';

function useSetup(tenantId: string, userSub: string | undefined) {
  const queryClient = useQueryClient();
  const query = useQuery(setupQueryOptions(userSub, tenantId));
  const change = useMutation({
    mutationFn: (action: () => Promise<void>) => action(),
    onSettled: () =>
      queryClient.invalidateQueries({
        queryKey: salesKeys.all(userSub, tenantId),
      }),
  });
  return { data: query.data, error: change.error ?? query.error, change };
}

/** The GST rate that every plan price includes. */
export function GstSetting({
  tenantId,
  userSub,
}: {
  tenantId: string;
  userSub: string | undefined;
}) {
  const { data, error, change } = useSetup(tenantId, userSub);
  return (
    <div className="space-y-2">
      {error != null && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(error, 'Unable to save this.')}
        </p>
      )}
      {data && (
        <Gst
          key={data.gstPercent}
          percent={data.gstPercent}
          busy={change.isPending}
          onSave={(percent) => change.mutate(() => setGst(tenantId, percent))}
        />
      )}
    </div>
  );
}

function Gst({
  percent,
  busy,
  onSave,
}: {
  percent: number;
  busy: boolean;
  onSave: (percent: number) => void;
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
        <Button type="button" size="sm" disabled={busy} onClick={() => onSave(Number(value))}>
          Save
        </Button>
      )}
      <span className="text-muted-foreground">Use 0 if you are not registered.</span>
    </div>
  );
}

/** A service's name, opening to what the employee gets for it. */
function ServiceDetails({ service, note }: { service?: Service; note?: string }) {
  if (!service) {
    return null;
  }
  return (
    <details>
      <summary className="cursor-pointer">
        {service.name}
        {note && <span className="text-muted-foreground"> · {note}</span>}
      </summary>
      <div className="space-y-1 py-2 text-muted-foreground">
        <p>{service.instructions ?? 'No instructions.'}</p>
        {service.prompt && (
          <p className="whitespace-pre-wrap rounded-md bg-background p-2 text-xs">
            {service.prompt}
          </p>
        )}
      </div>
    </details>
  );
}

/** What one plan delivers and where its price goes. */
export function PlanBreakdown({
  tenantId,
  userSub,
  planId,
}: {
  tenantId: string;
  userSub: string | undefined;
  planId: string;
}) {
  const { data, error, change } = useSetup(tenantId, userSub);
  const plan = data?.plans.find((candidate) => candidate.id === planId);
  return (
    <Card>
      <CardHeader className="space-y-1.5">
        <CardTitle className="text-lg">Services and costs</CardTitle>
        <CardDescription>Sales already made keep what was set when they were sold.</CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">
        {error != null && (
          <p role="alert" className="text-sm text-destructive">
            {getErrorMessage(error, 'Unable to save this.')}
          </p>
        )}
        {data && plan && (
          <Breakdown
            key={plan.id}
            tenantId={tenantId}
            plan={plan}
            setup={data}
            busy={change.isPending}
            onSave={(breakdown) => change.mutate(() => saveBreakdown(tenantId, plan.id, breakdown))}
          />
        )}
      </CardContent>
    </Card>
  );
}

function Breakdown({
  tenantId,
  plan,
  setup,
  busy,
  onSave,
}: {
  tenantId: string;
  plan: SalePlan;
  setup: Setup;
  busy: boolean;
  onSave: (breakdown: { serviceIds: string[]; costLines: CostLine[] }) => void;
}) {
  const [serviceIds, setServiceIds] = useState(plan.serviceIds);
  const [lines, setLines] = useState<CostLine[]>(plan.costLines);
  const money = profitOf(plan.price, setup.gstPercent, lines);
  const samples = setup.services
    .filter((service) => service.beforePayment)
    .sort((a, b) => SERVICE_TYPES.indexOf(a.type) - SERVICE_TYPES.indexOf(b.type));
  const paid = setup.services.filter((service) => !service.beforePayment);
  const byId = new Map(paid.map((service) => [service.id, service]));
  const changeLine = (index: number, change: Partial<CostLine>) =>
    setLines(lines.map((line, at) => (at === index ? { ...line, ...change } : line)));
  const move = (index: number, by: number) => {
    const next = [...serviceIds];
    [next[index], next[index + by]] = [next[index + by], next[index]];
    setServiceIds(next);
  };

  return (
    <div className="space-y-5">
      <fieldset className="space-y-2">
        <legend className="text-sm font-semibold">Services, in the order they are done</legend>
        <ol className="space-y-1.5 text-sm">
          {samples.map((service) => (
            <li key={service.id} className="rounded-md bg-muted px-3 py-2">
              <ServiceDetails service={service} note="before payment, in every plan" />
            </li>
          ))}
          {serviceIds.map((id, index) => (
            <li key={id} className="flex items-center gap-2 rounded-md border px-3 py-1.5">
              <span className="min-w-0 flex-1">
                <ServiceDetails service={byId.get(id)} />
              </span>
              <Button
                type="button"
                size="sm"
                variant="ghost"
                aria-label={`Move ${byId.get(id)?.name} up`}
                disabled={index === 0}
                onClick={() => move(index, -1)}
              >
                ↑
              </Button>
              <Button
                type="button"
                size="sm"
                variant="ghost"
                aria-label={`Move ${byId.get(id)?.name} down`}
                disabled={index === serviceIds.length - 1}
                onClick={() => move(index, 1)}
              >
                ↓
              </Button>
              <Button
                type="button"
                size="sm"
                variant="ghost"
                onClick={() => setServiceIds(serviceIds.filter((other) => other !== id))}
              >
                Remove
              </Button>
            </li>
          ))}
        </ol>
        {paid.length === 0 ? (
          <p className="text-sm text-muted-foreground">
            Add services on{' '}
            <Link to={`/workspaces/${tenantId}/services`} className="text-primary underline">
              Services
            </Link>{' '}
            first.
          </p>
        ) : (
          <select
            aria-label="Add a service to this plan"
            value=""
            disabled={serviceIds.length >= 15}
            onChange={(event) => setServiceIds([...serviceIds, event.target.value])}
            className={INPUT}
          >
            <option value="">Add a service...</option>
            {paid
              .filter((service) => !serviceIds.includes(service.id))
              .map((service) => (
                <option key={service.id} value={service.id}>
                  {service.name}
                </option>
              ))}
          </select>
        )}
      </fieldset>

      <fieldset className="space-y-2">
        <legend className="text-sm font-semibold">Where the price goes</legend>
        {lines.map((line, index) => (
          <div key={index} className="flex flex-wrap items-center gap-2">
            <input
              aria-label="Name of the cost"
              placeholder="For example, Ad budget"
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
                changeLine(index, {
                  kind: event.target.value as CostLine['kind'],
                })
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
                disabled={
                  !line.incentive && (line.adBudget || lines.some((other) => other.incentive))
                }
                onChange={(event) => changeLine(index, { incentive: event.target.checked })}
              />
              Seller's incentive
            </label>
            <label className="flex items-center gap-1.5 text-xs">
              <input
                type="checkbox"
                checked={line.adBudget}
                disabled={
                  !line.adBudget && (line.incentive || lines.some((other) => other.adBudget))
                }
                onChange={(event) => changeLine(index, { adBudget: event.target.checked })}
              />
              Ad budget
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
        <Button
          type="button"
          size="sm"
          variant="outline"
          disabled={lines.length >= 10}
          onClick={() =>
            setLines([
              ...lines,
              {
                name: '',
                kind: 'AMOUNT',
                value: 0,
                visible: false,
                incentive: false,
                adBudget: false,
              },
            ])
          }
        >
          Add cost
        </Button>
      </fieldset>

      <Button
        type="button"
        disabled={busy || lines.some((line) => !line.name.trim() || Number.isNaN(line.value))}
        onClick={() => onSave({ serviceIds, costLines: lines })}
      >
        Save services and costs
      </Button>
    </div>
  );
}
