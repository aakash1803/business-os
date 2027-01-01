import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { formatRupees } from '@/features/leads/revenue-api';
import {
  addManualWork,
  addWorkImage,
  boardKeys,
  boardQueryOptions,
  generateWork,
  STATUS_LABELS,
  workDetailQueryOptions,
  workOptionsQueryOptions,
  unpaidWork,
} from '@/features/work/board-api';
import {
  ImagePicker,
  pastedImages,
  PendingThumbnail,
} from '@/features/work/ClientImages';
import { BusinessDetails } from '@/features/work/BusinessDetails';
import { PayForm } from '@/features/work/PayForm';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'h-11 w-full rounded-md border border-input bg-background px-3 text-sm';

/** What the client wants, and the work made from it. */
export function InterestedCard({
  tenantId,
  leadId,
  userSub,
}: {
  tenantId: string;
  leadId: string;
  userSub: string | undefined;
}) {
  const board = useQuery(boardQueryOptions(userSub, tenantId)).data;
  // Held here because the form is replaced once the work exists.
  const [toast, setToast] = useState('');
  // The lead the form was opened for, so that it is closed again on the next lead.
  const [addingFor, setAddingFor] = useState('');
  useEffect(() => {
    if (!toast) return;
    const timer = setTimeout(() => setToast(''), 3000);
    return () => clearTimeout(timer);
  }, [toast]);
  if (!board) {
    return null;
  }
  const mine = board.cards.filter((card) => card.leadId === leadId);
  const unpaid = unpaidWork(mine, leadId);

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">Interested in</CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {mine.length > 0 && (
          <ul className="space-y-1 text-sm">
            {mine.map((card) => (
              <li key={card.id}>
                <Link
                  to={`/workspaces/${tenantId}/work/${card.id}`}
                  className="font-medium text-primary underline-offset-4 hover:underline"
                >
                  {card.title}
                </Link>
                <span className="text-muted-foreground">
                  {' '}
                  · {STATUS_LABELS[card.status]} · {card.done}/{card.total} done ·{' '}
                  {card.paid ? 'Paid' : 'Not paid'}
                </span>
                <SavedDetails tenantId={tenantId} userSub={userSub} workId={card.id} />
              </li>
            ))}
          </ul>
        )}
        {unpaid ? (
          <Unpaid tenantId={tenantId} userSub={userSub} workId={unpaid.id} />
        ) : mine.length > 0 && addingFor !== leadId ? (
          <Button type="button" onClick={() => setAddingFor(leadId)}>
            Add another interested plan
          </Button>
        ) : (
          <>
            <Generate
              key={leadId}
              tenantId={tenantId}
              leadId={leadId}
              userSub={userSub}
              onDone={(message) => {
                setToast(message);
                setAddingFor('');
              }}
            />
            {mine.length > 0 && (
              <Button type="button" variant="ghost" onClick={() => setAddingFor('')}>
                Cancel
              </Button>
            )}
          </>
        )}
        {toast && (
          <div
            role="status"
            className="fixed bottom-20 right-4 z-50 max-w-sm animate-[toast-up_0.3s_ease-out] rounded-lg bg-emerald-700 px-4 py-3 text-sm font-medium text-white shadow-lg lg:bottom-4"
          >
            {toast}
          </div>
        )}
      </CardContent>
    </Card>
  );
}

/** What was pasted in when the work was made, still editable from the lead. */
function SavedDetails({
  tenantId,
  userSub,
  workId,
}: {
  tenantId: string;
  userSub: string | undefined;
  workId: string;
}) {
  const queryClient = useQueryClient();
  const query = useQuery(workDetailQueryOptions(userSub, tenantId, workId));
  const change = useMutation({
    mutationFn: (action: () => Promise<void>) => action(),
    onSettled: () =>
      queryClient.invalidateQueries({ queryKey: boardKeys.all(userSub, tenantId) }),
  });
  const failed = change.error ?? query.error;

  return (
    <div className="mt-2 space-y-2 rounded-lg border p-3">
      {failed != null && (
        <p role="alert" className="text-destructive">
          {getErrorMessage(failed, 'Unable to load or save the client details.')}
        </p>
      )}
      {query.data && (
        <BusinessDetails
          tenantId={tenantId}
          workId={workId}
          work={query.data}
          busy={change.isPending}
          run={change.mutate}
        />
      )}
    </div>
  );
}

function Unpaid({
  tenantId,
  userSub,
  workId,
}: {
  tenantId: string;
  userSub: string | undefined;
  workId: string;
}) {
  const work = useQuery(workDetailQueryOptions(userSub, tenantId, workId)).data;
  if (!work?.canPay || work.paymentWaiting) {
    return null;
  }
  return (
    <div className="space-y-2 rounded-lg border-2 border-yellow-500 bg-yellow-100 p-3">
      <p className="text-sm font-semibold text-yellow-950">The client has not paid yet</p>
      <PayForm
        tenantId={tenantId}
        userSub={userSub}
        workId={workId}
        agreed={work.agreedAmount}
      />
    </div>
  );
}

/** The work form, for a lead, or for a client named by their phone number. */
export function Generate({
  tenantId,
  leadId,
  phone,
  userSub,
  onDone,
}: {
  tenantId: string;
  leadId?: string;
  phone?: string;
  userSub: string | undefined;
  onDone: (message: string) => void;
}) {
  const queryClient = useQueryClient();
  const options = useQuery(workOptionsQueryOptions(userSub, tenantId)).data;
  const [planId, setPlanId] = useState('');
  const [chosen, setChosen] = useState<string[]>([]);
  // Empty means the sum of the prices.
  const [typed, setTyped] = useState('');
  const [details, setDetails] = useState('');
  const [images, setImages] = useState<File[]>([]);

  const plan = options?.plans.find((each) => each.planId === planId);
  // What the plan already delivers is not offered again.
  const extras = (options?.services ?? []).filter(
    (service) => !plan || (!service.inEveryPlan && !plan.serviceIds.includes(service.id)),
  );
  const picked = extras.filter((service) => chosen.includes(service.id));
  const total = (plan?.price ?? 0) + picked.reduce((sum, each) => sum + (each.price ?? 0), 0);
  const amount = typed === '' ? total : Number(typed);
  const ready =
    (Boolean(plan) || picked.length > 0) &&
    amount >= 1 &&
    details.trim() !== '' &&
    (Boolean(leadId) || Boolean(phone?.trim()));
  const addImages = (files: File[]) => setImages((current) => [...current, ...files].slice(0, 10));

  const generate = useMutation({
    mutationFn: async () => {
      const body = {
        planId: plan?.planId ?? null,
        serviceIds: picked.map((service) => service.id),
        amount,
        details,
      };
      const { id } = leadId
        ? await generateWork(tenantId, leadId, body)
        : await addManualWork(tenantId, { ...body, phone: phone ?? '' });
      // The work exists now, so a failed upload is reported there rather than generating again.
      let failedImages = 0;
      for (const image of images) {
        await addWorkImage(tenantId, id, image).catch(() => failedImages++);
      }
      return failedImages;
    },
    onSuccess: async (failedImages) => {
      onDone(
        failedImages === 0
          ? 'Work generated'
          : `Work generated, but ${failedImages} image(s) did not upload. Add them on the work card.`,
      );
      await queryClient.invalidateQueries({ queryKey: boardKeys.all(userSub, tenantId) });
    },
  });

  if (!options) {
    return null;
  }
  if (options.plans.length === 0 && options.services.length === 0) {
    return (
      <p className="text-sm text-muted-foreground">
        The owner has not added any plans or services yet.
      </p>
    );
  }

  return (
    <div className="space-y-3">
      <label className="block space-y-1.5 text-sm font-medium">
        Plan
        <select value={planId} onChange={(event) => setPlanId(event.target.value)} className={INPUT}>
          <option value="">No plan</option>
          {options.plans.map((each) => (
            <option key={each.planId} value={each.planId}>
              {each.name} · {formatRupees(each.price)}
            </option>
          ))}
        </select>
      </label>
      {extras.length > 0 && (
        <fieldset className="space-y-1.5">
          <legend className="text-sm font-medium">
            {plan ? 'Extra services' : 'Services'}
          </legend>
          {extras.map((service) => (
            <label key={service.id} className="flex items-center gap-2 text-sm">
              <input
                type="checkbox"
                checked={chosen.includes(service.id)}
                onChange={(event) =>
                  setChosen(
                    event.target.checked
                      ? [...chosen, service.id]
                      : chosen.filter((id) => id !== service.id),
                  )
                }
              />
              {service.name}
              <span className="text-muted-foreground">
                {service.price === null ? 'no price set' : formatRupees(service.price)}
              </span>
            </label>
          ))}
        </fieldset>
      )}
      <label className="block space-y-1.5 text-sm font-medium">
        Agreed price (₹)
        <input
          type="number"
          min="1"
          step="0.01"
          value={typed === '' ? (total || '') : typed}
          onChange={(event) => setTyped(event.target.value)}
          className={INPUT}
        />
      </label>
      <div className="space-y-3" onPaste={(event) => addImages(pastedImages(event))}>
        <label className="block space-y-1.5 text-sm font-medium">
          Client details (required)
          <textarea
            rows={5}
            required
            maxLength={4000}
            value={details}
            onChange={(event) => setDetails(event.target.value)}
            placeholder="Paste what the client told you on the call or in chat"
            className="w-full rounded-md border border-input bg-background p-3 text-sm font-normal"
          />
        </label>
        <p className="text-sm font-medium">Images from the client (optional)</p>
        {images.length > 0 && (
          <ul className="flex flex-wrap gap-3">
            {images.map((image, index) => (
              <PendingThumbnail
                key={`${index}-${image.name}-${image.lastModified}`}
                file={image}
                onRemove={() => setImages(images.filter((_, other) => other !== index))}
              />
            ))}
          </ul>
        )}
        <ImagePicker disabled={generate.isPending} onPick={addImages} />
      </div>
      <Button
        type="button"
        className="h-12 w-full text-base"
        disabled={!ready || generate.isPending}
        onClick={() => generate.mutate()}
      >
        {generate.isPending ? 'Generating...' : 'Generate work'}
      </Button>
      {generate.isError && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(generate.error, 'Unable to generate the work.')}
        </p>
      )}
    </div>
  );
}
