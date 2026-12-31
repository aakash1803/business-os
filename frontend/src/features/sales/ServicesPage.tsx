import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Badge } from '@/components/ui/badge';
import { TABLE } from '@/components/ui/data-table';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import { formatRupees } from '@/features/leads/revenue-api';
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
  // null: the dialog is closed. 'new': adding. Otherwise the service being edited.
  const [editing, setEditing] = useState<Service | 'new' | null>(null);
  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: salesKeys.all(userSub, tenantId) });
  const remove = useMutation({
    mutationFn: (id: string) => deleteService(tenantId, id),
    onSettled: refresh,
  });
  const failed = remove.error ?? query.error;
  const services = [...(query.data?.services ?? [])].sort(
    (a, b) => SERVICE_TYPES.indexOf(a.type) - SERVICE_TYPES.indexOf(b.type),
  );

  function handleDelete(service: Service) {
    if (window.confirm(`Delete "${service.name}"?`)) {
      remove.mutate(service.id);
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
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
        <Button type="button" size="sm" onClick={() => setEditing('new')}>
          Add service
        </Button>
      </div>
      {failed != null && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(failed, 'Unable to change the services.')}
        </p>
      )}
      {!query.data ? (
        !query.isError && (
          <p role="status" className="text-sm text-muted-foreground">
            Loading services...
          </p>
        )
      ) : services.length === 0 ? (
        <p className="text-sm text-muted-foreground">No services yet. Add the first one.</p>
      ) : (
        <div className={TABLE.wrap}>
          <table className={TABLE.table}>
            <thead className={TABLE.head}>
              <tr>
                <th scope="col" className={TABLE.th}>
                  Service
                </th>
                <th scope="col" className={TABLE.th}>
                  Type of work
                </th>
                <th scope="col" className={`${TABLE.th} text-right`}>
                  Price
                </th>
                <th scope="col" className={`${TABLE.th} text-center`}>
                  Before payment
                </th>
                <th scope="col" className={`${TABLE.th} text-center`}>
                  Prompt
                </th>
                <th scope="col" className={`${TABLE.th} text-center`}>
                  Instructions
                </th>
                <th scope="col" className={TABLE.th}>
                  <span className="sr-only">Actions</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {services.map((service) => (
                <tr key={service.id} className={TABLE.row}>
                  <th scope="row" className={`${TABLE.td} font-medium`}>
                    {service.name}
                  </th>
                  <td className={TABLE.td}>
                    <Badge variant="secondary">{TYPE_LABELS[service.type]}</Badge>
                  </td>
                  <td className={`${TABLE.td} text-right tabular-nums`}>
                    {service.price === null ? '—' : formatRupees(service.price)}
                  </td>
                  <td className={`${TABLE.td} text-center`}>
                    {service.beforePayment ? 'Yes' : 'No'}
                  </td>
                  <td className={`${TABLE.td} text-center`}>{service.prompt ? 'Yes' : '—'}</td>
                  <td className={`${TABLE.td} text-center`}>{service.instructions ? 'Yes' : '—'}</td>
                  <td className={`${TABLE.td} whitespace-nowrap text-right`}>
                    <Button
                      type="button"
                      size="sm"
                      variant="ghost"
                      disabled={remove.isPending}
                      onClick={() => setEditing(service)}
                    >
                      Edit
                    </Button>
                    <Button
                      type="button"
                      size="sm"
                      variant="ghost"
                      disabled={remove.isPending}
                      onClick={() => handleDelete(service)}
                    >
                      Delete
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {editing && (
        <ServiceDialog
          tenantId={tenantId}
          service={editing === 'new' ? null : editing}
          onSaved={async () => {
            await refresh();
            setEditing(null);
          }}
          onClose={() => setEditing(null)}
        />
      )}
    </div>
  );
}

/** Adds a service, or edits one when it is given. */
function ServiceDialog({
  tenantId,
  service,
  onSaved,
  onClose,
}: {
  tenantId: string;
  service: Service | null;
  onSaved: () => unknown;
  onClose: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const save = useMutation({
    mutationFn: (wanted: Omit<Service, 'id'>) => saveService(tenantId, wanted, service?.id),
    onSuccess: onSaved,
  });
  // showModal keeps the focus inside and lets Escape close it.
  useEffect(() => {
    dialog.current?.showModal();
  }, []);
  const [name, setName] = useState(service?.name ?? '');
  const [type, setType] = useState<ServiceType>(service?.type ?? 'TEXT');
  const [prompt, setPrompt] = useState(service?.prompt ?? '');
  const [instructions, setInstructions] = useState(service?.instructions ?? '');
  const [beforePayment, setBeforePayment] = useState(service?.beforePayment ?? false);
  const [price, setPrice] = useState(service?.price == null ? '' : String(service.price));
  const ready = name.trim() !== '';

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (ready && !save.isPending) {
      save.mutate({
        name: name.trim(),
        type,
        prompt: prompt.trim() || null,
        instructions: instructions.trim() || null,
        beforePayment: beforePayment && type !== 'AD_CAMPAIGN',
        price: price === '' ? null : Number(price),
      });
    }
  }

  return (
    <dialog
      ref={dialog}
      onClose={onClose}
      aria-labelledby="service-dialog-title"
      className="m-auto max-h-[90vh] w-[calc(100%-2rem)] max-w-xl overflow-y-auto rounded-xl border bg-background p-6 shadow-lg backdrop:bg-black/40"
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        <h2 id="service-dialog-title" className="text-lg font-semibold">
          {service ? 'Edit service' : 'Add service'}
        </h2>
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
        <label className="block space-y-1 text-sm font-medium">
          Price in ₹ when sold on its own (optional)
          <input
            type="number"
            min="0"
            step="0.01"
            value={price}
            onChange={(event) => setPrice(event.target.value)}
            className={INPUT}
          />
        </label>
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
        {save.error && (
          <p role="alert" className="text-sm text-destructive">
            {getErrorMessage(save.error, 'Unable to save the service.')}
          </p>
        )}
        <div className="flex justify-end gap-2">
          <Button type="button" size="sm" variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" size="sm" disabled={!ready || save.isPending}>
            Save
          </Button>
        </div>
      </form>
    </dialog>
  );
}
