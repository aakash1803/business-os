import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { Tabs } from '@/components/ui/tabs';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import {
  deleteService,
  salesKeys,
  saveService,
  SERVICE_TYPES,
  setupQueryOptions,
  type Service,
  type ServiceType,
} from '@/features/sales/sales-api';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'w-full rounded-md border border-input bg-background px-3 py-2 text-sm';
const NEW = 'new';

const TYPE_LABELS: Record<ServiceType, string> = {
  TEXT: 'Text',
  IMAGE: 'Image',
  VIDEO: 'Video',
  WEBSITE: 'Website link',
  AD_CAMPAIGN: 'Ad campaign',
  GENERAL: 'General',
};

export function ServicesPage() {
  return (
    <OwnerOnly>
      {(tenantId, userSub) => <ServicesView key={tenantId} tenantId={tenantId} userSub={userSub} />}
    </OwnerOnly>
  );
}

function ServicesView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const queryClient = useQueryClient();
  const query = useQuery(setupQueryOptions(userSub, tenantId));
  const data = query.data;
  const [params, setParams] = useSearchParams();
  const selected = params.get('service');
  const setSelected = (id: string | null) =>
    setParams(id ? { service: id } : {}, { replace: true });
  // A new key after saving a new service empties the form.
  const [added, setAdded] = useState(0);
  const change = useMutation({
    mutationFn: (action: () => Promise<void>) => action(),
    onSettled: () =>
      queryClient.invalidateQueries({
        queryKey: salesKeys.all(userSub, tenantId),
      }),
  });
  const failed = change.error ?? query.error;
  const services = [...(data?.services ?? [])].sort(
    (a, b) => SERVICE_TYPES.indexOf(a.type) - SERVICE_TYPES.indexOf(b.type),
  );
  const current = selected ?? services[0]?.id ?? NEW;
  const service = services.find((candidate) => candidate.id === current) ?? null;

  return (
    <div className="mx-auto max-w-3xl space-y-4">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">Services</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Each service is one piece of work. Put them into plans on{' '}
          <Link to={`/workspaces/${tenantId}/billing`} className="text-primary underline">
            Billing
          </Link>
          .
        </p>
      </div>
      {failed != null && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(failed, 'Unable to save this.')}
        </p>
      )}
      {data && (
        <>
          <Tabs
            label="Services"
            selected={service?.id ?? NEW}
            onSelect={(id) => {
              change.reset();
              setSelected(id);
            }}
            tabs={[
              ...services.map((each) => ({ id: each.id, label: each.name })),
              { id: NEW, label: '+ Add service' },
            ]}
          />
          <ServiceForm
            key={service?.id ?? `${NEW}-${added}`}
            service={service}
            busy={change.isPending}
            onSave={(wanted) =>
              change.mutate(async () => {
                await saveService(tenantId, wanted, service?.id);
                if (!service) {
                  setAdded((count) => count + 1);
                }
              })
            }
            onDelete={(gone) => {
              if (window.confirm(`Delete "${gone.name}"?`)) {
                change.mutate(async () => {
                  await deleteService(tenantId, gone.id);
                  setSelected(null);
                });
              }
            }}
          />
        </>
      )}
    </div>
  );
}

function ServiceForm({
  service,
  busy,
  onSave,
  onDelete,
}: {
  service: Service | null;
  busy: boolean;
  onSave: (service: Omit<Service, 'id'>) => void;
  onDelete: (service: Service) => void;
}) {
  const [name, setName] = useState(service?.name ?? '');
  const [type, setType] = useState<ServiceType>(service?.type ?? 'TEXT');
  const [prompt, setPrompt] = useState(service?.prompt ?? '');
  const [instructions, setInstructions] = useState(service?.instructions ?? '');
  const [beforePayment, setBeforePayment] = useState(service?.beforePayment ?? false);
  const ready = name.trim() !== '';

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (ready && !busy) {
      onSave({
        name: name.trim(),
        type,
        prompt: prompt.trim() || null,
        instructions: instructions.trim() || null,
        beforePayment: beforePayment && type !== 'AD_CAMPAIGN',
      });
    }
  }

  return (
    <Card>
      <CardContent className="p-6">
        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <label className="space-y-1 text-sm font-medium">
              Title
              <input
                placeholder="For example, Advert text"
                maxLength={100}
                value={name}
                onChange={(event) => setName(event.target.value)}
                className={INPUT}
              />
            </label>
            <label className="space-y-1 text-sm font-medium">
              Type of work
              <select
                value={type}
                onChange={(event) => setType(event.target.value as ServiceType)}
                className={INPUT}
              >
                {SERVICE_TYPES.map((value) => (
                  <option key={value} value={value}>
                    {TYPE_LABELS[value]}
                  </option>
                ))}
              </select>
            </label>
          </div>
          <label className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              checked={beforePayment && type !== 'AD_CAMPAIGN'}
              disabled={type === 'AD_CAMPAIGN'}
              onChange={(event) => setBeforePayment(event.target.checked)}
            />
            Done before the client pays (a sample, part of every plan)
          </label>
          <label className="block space-y-1 text-sm font-medium">
            Prompt the employee copies (optional)
            <textarea
              rows={6}
              maxLength={4000}
              placeholder="For example: Write advertisement points in {language} for {business_details}"
              value={prompt}
              onChange={(event) => setPrompt(event.target.value)}
              className={INPUT}
            />
          </label>
          <p className="text-xs text-muted-foreground">
            These will be filled in for the employee: {'{business_details}'}, {'{language}'},{' '}
            {'{approved_text}'}.
          </p>
          <label className="block space-y-1 text-sm font-medium">
            Instructions for the employee (optional)
            <textarea
              rows={3}
              maxLength={1000}
              value={instructions}
              onChange={(event) => setInstructions(event.target.value)}
              className={INPUT}
            />
          </label>
          <div className="flex gap-2">
            <Button type="submit" disabled={!ready || busy}>
              {service ? 'Save service' : 'Add service'}
            </Button>
            {service && (
              <Button
                type="button"
                variant="ghost"
                disabled={busy}
                onClick={() => onDelete(service)}
              >
                Delete
              </Button>
            )}
          </div>
        </form>
      </CardContent>
    </Card>
  );
}
