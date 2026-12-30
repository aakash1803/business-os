import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft, Check, Copy } from 'lucide-react';
import { Link, useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { leadKeys } from '@/features/leads/lead-api';
import { PaymentReceived } from '@/features/leads/PaymentReceived';
import { formatRupees } from '@/features/leads/revenue-api';
import { localToday } from '@/features/tasks/task-api';
import {
  addVersion,
  approveVersion,
  clientWorkQueryOptions,
  fillPrompt,
  markStepDone,
  saveDetails,
  startClientWork,
  workKeys,
  type ClientWork,
  type Version,
  type WorkStep,
} from '@/features/work/work-api';
import {
  allowFolder,
  chooseFolder,
  filePath,
  foldersSupported,
  readFile,
  saveFile,
  savedFolder,
  type Folder,
} from '@/features/work/work-folder';
import { getErrorMessage } from '@/lib/errors';

const INPUT = 'w-full rounded-md border border-input bg-background px-3 py-2 text-sm';

type Run = (action: () => Promise<unknown>) => void;

const when = (instant: string) =>
  new Date(instant).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' });

export function ClientWorkPage() {
  const { tenantId, leadId = '' } = useParams<{ tenantId: string; leadId: string }>();
  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading client work..."
      errorTitle="Unable to load this client's work"
    >
      {(context, { userSub }) => (
        <WorkView key={leadId} tenantId={context.tenantId} leadId={leadId} userSub={userSub} />
      )}
    </TenantWorkspaceBoundary>
  );
}

/** The folder on this computer, if one has been chosen and may be used. */
function useFolder() {
  const client = useQueryClient();
  const query = useQuery({
    queryKey: ['workFolder'],
    queryFn: savedFolder,
    gcTime: 0,
    // A folder handle cannot be compared or copied.
    structuralSharing: false,
  });
  const after = (action: Promise<void>) =>
    // Closing the picker is not an error worth showing.
    void action
      .catch(() => undefined)
      .then(() => client.invalidateQueries({ queryKey: ['workFolder'] }));
  return {
    folder: query.data?.allowed ? query.data.folder : null,
    blocked: query.data && !query.data.allowed ? query.data.folder : null,
    choose: () => after(chooseFolder()),
    allow: (folder: Folder) => after(allowFolder(folder)),
  };
}

function WorkView({
  tenantId,
  leadId,
  userSub,
}: {
  tenantId: string;
  leadId: string;
  userSub: string | undefined;
}) {
  const queryClient = useQueryClient();
  const query = useQuery(clientWorkQueryOptions(userSub, tenantId, leadId));
  const work = query.data;
  const files = useFolder();
  const change = useMutation({
    mutationFn: (action: () => Promise<unknown>) => action(),
    onSettled: () => queryClient.invalidateQueries({ queryKey: workKeys.all(userSub, tenantId) }),
  });
  const failed = change.error ?? query.error;

  return (
    <div className="mx-auto max-w-4xl space-y-4">
      <Link
        to={`/workspaces/${tenantId}/leads/${leadId}`}
        className="inline-flex items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"
      >
        <ArrowLeft className="h-4 w-4" aria-hidden="true" />
        Back to the lead
      </Link>
      {failed != null && (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(failed, 'Unable to save this.')}
        </p>
      )}
      {!work ? (
        !query.isError && (
          <p role="status" className="text-sm text-muted-foreground">
            Loading...
          </p>
        )
      ) : (
        <>
          <div className="flex flex-wrap items-center gap-3">
            <h1 className="text-2xl font-bold tracking-tight text-slate-900">{work.name}</h1>
            <span className="text-muted-foreground">{work.phone}</span>
            <Badge variant="secondary">
              {work.payment?.status === 'REPORTED'
                ? 'Waiting for verification'
                : work.payment?.status === 'CONFIRMED'
                  ? 'Paid'
                  : 'Not paid yet'}
            </Badge>
          </div>
          {work.canStart && (
            <Button
              type="button"
              disabled={change.isPending}
              onClick={() => change.mutate(() => startClientWork(tenantId, leadId))}
            >
              {work.started ? 'Start new work' : 'Start work'}
            </Button>
          )}
          {!work.started && !work.canStart && (
            <p className="text-sm text-muted-foreground">No work was started for this lead.</p>
          )}
          {work.started && (
            <Started
              tenantId={tenantId}
              work={work}
              files={files}
              busy={change.isPending}
              run={change.mutate}
            />
          )}
          <Payment
            tenantId={tenantId}
            work={work}
            userSub={userSub}
            onPaid={() =>
              Promise.all([
                queryClient.invalidateQueries({ queryKey: workKeys.all(userSub, tenantId) }),
                queryClient.invalidateQueries({ queryKey: leadKeys.all(userSub, tenantId) }),
              ])
            }
          />
        </>
      )}
    </div>
  );
}

/** The client's money: what was recorded, and the form to record it. */
function Payment({
  tenantId,
  work,
  userSub,
  onPaid,
}: {
  tenantId: string;
  work: ClientWork;
  userSub: string | undefined;
  onPaid: () => Promise<unknown>;
}) {
  const { payment } = work;
  if (!payment && !work.canPay) {
    return null;
  }
  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">Payment</CardTitle>
      </CardHeader>
      <CardContent className="space-y-3">
        {payment && (
          <p className="text-sm">
            <strong>{formatRupees(payment.amount)}</strong>
            {payment.planName && ` for ${payment.planName}`}
            {payment.reference && ` · ${payment.reference}`} · {when(payment.at)}
            <span className="block text-muted-foreground">
              {payment.status === 'REPORTED'
                ? 'Waiting for the owner to verify it. The paid work opens after that.'
                : payment.status === 'CONFIRMED'
                  ? 'Verified by the owner.'
                  : `Rejected${payment.rejectReason ? `: ${payment.rejectReason}` : ''}.`}
            </span>
          </p>
        )}
        {work.canPay && (
          <div className="max-w-sm">
            <PaymentReceived
              tenantId={tenantId}
              leadId={work.leadId}
              userSub={userSub}
              onPaid={onPaid}
            />
          </div>
        )}
      </CardContent>
    </Card>
  );
}

function Started({
  tenantId,
  work,
  files,
  busy,
  run,
}: {
  tenantId: string;
  work: ClientWork;
  files: ReturnType<typeof useFolder>;
  busy: boolean;
  run: Run;
}) {
  const [details, setDetails] = useState(work.businessDetails ?? '');
  const [language, setLanguage] = useState(work.language);
  const editable = work.steps.some((step) => step.editable);
  const approvedText =
    work.steps
      .filter((step) => step.type === 'TEXT')
      .flatMap((step) => step.versions)
      .find((version) => version.approved)?.content ?? '';
  const save = () => {
    if (details !== (work.businessDetails ?? '') || language !== work.language) {
      run(() => saveDetails(tenantId, work.leadId, { businessDetails: details, language }));
    }
  };

  return (
    <>
      <Card>
        <CardHeader>
          <CardTitle className="text-lg">About the business</CardTitle>
        </CardHeader>
        <CardContent className="space-y-3">
          <label className="block space-y-1 text-sm font-medium">
            Business details (from the client or their card)
            <textarea
              rows={4}
              maxLength={4000}
              value={details}
              disabled={!editable}
              onChange={(event) => setDetails(event.target.value)}
              onBlur={save}
              className={INPUT}
            />
          </label>
          <label className="block max-w-xs space-y-1 text-sm font-medium">
            Language
            <input
              maxLength={40}
              value={language}
              disabled={!editable}
              onChange={(event) => setLanguage(event.target.value)}
              onBlur={save}
              className={INPUT}
            />
          </label>
        </CardContent>
      </Card>

      <div className="flex flex-wrap items-center gap-3 rounded-lg border px-4 py-3 text-sm">
        {!foldersSupported() ? (
          <span>Saving and previewing files needs Chrome or Edge.</span>
        ) : files.folder ? (
          <>
            <span>
              Files are kept on this computer in <strong>{files.folder.name}</strong>.
            </span>
            <Button type="button" size="sm" variant="outline" onClick={files.choose}>
              Change folder
            </Button>
          </>
        ) : files.blocked ? (
          <>
            <span>The browser needs your permission to open the folder again.</span>
            <Button type="button" size="sm" onClick={() => files.allow(files.blocked!)}>
              Allow {files.blocked.name}
            </Button>
          </>
        ) : (
          <>
            <span>Choose the folder on this computer where client files are kept.</span>
            <Button type="button" size="sm" onClick={files.choose}>
              Choose folder
            </Button>
          </>
        )}
      </div>

      <ol className="space-y-4">
        {work.steps.map((step, index) => (
          <li key={step.id}>
            <Step
              number={index + 1}
              tenantId={tenantId}
              work={work}
              step={step}
              folder={files.folder}
              values={{ businessDetails: details, language, approvedText }}
              busy={busy}
              run={run}
            />
          </li>
        ))}
      </ol>
    </>
  );
}

function CopyButton({ text, label }: { text: string; label: string }) {
  const [copied, setCopied] = useState(false);
  return (
    <Button
      type="button"
      size="sm"
      variant="outline"
      onClick={() => void navigator.clipboard.writeText(text).then(() => setCopied(true))}
    >
      <Copy className="h-4 w-4" aria-hidden="true" />
      {copied ? 'Copied' : label}
    </Button>
  );
}

function Step({
  number,
  tenantId,
  work,
  step,
  folder,
  values,
  busy,
  run,
}: {
  number: number;
  tenantId: string;
  work: ClientWork;
  step: WorkStep;
  folder: Folder | null;
  values: { businessDetails: string; language: string; approvedText: string };
  busy: boolean;
  run: Run;
}) {
  const [text, setText] = useState('');
  const written = step.type === 'TEXT' || step.type === 'WEBSITE';
  const prompt = step.prompt ? fillPrompt(step.prompt, values) : null;
  const newest = [...step.versions].reverse();

  function keep(file: File) {
    const next = (newest[0]?.number ?? 0) + 1;
    const path = filePath(work, step.title, localToday(), step.type, next, file.name);
    run(async () => {
      await saveFile(folder!, path, file);
      await addVersion(tenantId, step.id, { fileName: path, fileSize: file.size });
    });
  }

  return (
    <Card>
      <CardHeader className="space-y-1">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <CardTitle className="text-lg">
            {number}. {step.title}
          </CardTitle>
          {step.completedAt && (
            <span className="inline-flex items-center gap-1 text-sm font-medium text-emerald-700">
              <Check className="h-4 w-4" aria-hidden="true" />
              Done {when(step.completedAt)}
              {step.completedBy && ` · ${step.completedBy}`}
            </span>
          )}
        </div>
        {step.instructions && <p className="text-sm text-muted-foreground">{step.instructions}</p>}
      </CardHeader>
      <CardContent className="space-y-3">
        {prompt && (
          <div className="space-y-1">
            <CopyButton key={prompt} text={prompt} label="Copy prompt" />
            <details className="text-xs text-muted-foreground">
              <summary className="cursor-pointer">Show the prompt</summary>
              <p className="whitespace-pre-wrap pt-1">{prompt}</p>
            </details>
          </div>
        )}
        {step.editable && written && (
          <form
            className="space-y-2"
            onSubmit={(event) => {
              event.preventDefault();
              run(async () => {
                await addVersion(tenantId, step.id, { content: text });
                setText('');
              });
            }}
          >
            <textarea
              rows={step.type === 'TEXT' ? 5 : 1}
              maxLength={10000}
              aria-label={step.type === 'TEXT' ? 'Text for the client' : 'Website link'}
              placeholder={step.type === 'TEXT' ? 'Paste the text here' : 'Paste the link here'}
              value={text}
              onChange={(event) => setText(event.target.value)}
              className={INPUT}
            />
            <Button type="submit" size="sm" disabled={busy || !text.trim()}>
              {step.type === 'TEXT' ? 'Save text' : 'Save link'}
            </Button>
          </form>
        )}
        {step.editable && !written && foldersSupported() && (
          <label className="block space-y-1 text-sm font-medium">
            Save the file you made into the client's folder
            <input
              type="file"
              accept={
                step.type === 'IMAGE' ? 'image/*' : step.type === 'VIDEO' ? 'video/*' : undefined
              }
              disabled={busy || !folder}
              onChange={(event) => {
                const file = event.target.files?.[0];
                if (file) {
                  keep(file);
                }
                event.target.value = '';
              }}
              className="block text-sm"
            />
          </label>
        )}
        {newest.length > 0 && (
          <ul className="divide-y rounded-md border">
            {newest.map((version) => (
              <li key={version.id} className="space-y-2 p-3 text-sm">
                <div className="flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
                  <strong className="text-foreground">Version {version.number}</strong>
                  <span>
                    {when(version.at)}
                    {version.by && ` · ${version.by}`}
                  </span>
                  {version.approved && <Badge>Client approved</Badge>}
                </div>
                {version.content != null && (
                  <>
                    <p className="whitespace-pre-wrap">{version.content}</p>
                    <div className="flex gap-2">
                      <CopyButton text={version.content} label="Copy" />
                      {step.editable && step.type === 'TEXT' && !version.approved && (
                        <Button
                          type="button"
                          size="sm"
                          disabled={busy}
                          onClick={() => run(() => approveVersion(tenantId, step.id, version.id))}
                        >
                          Client approved this
                        </Button>
                      )}
                    </div>
                  </>
                )}
                {version.fileName != null && (
                  <SavedFile type={step.type} version={version} folder={folder} />
                )}
              </li>
            ))}
          </ul>
        )}
        {step.editable && step.type !== 'TEXT' && !step.completedAt && (
          <Button
            type="button"
            size="sm"
            disabled={busy}
            onClick={() => run(() => markStepDone(tenantId, step.id))}
          >
            Done
          </Button>
        )}
      </CardContent>
    </Card>
  );
}

/** Shows the file if it is in the folder on this computer. */
function SavedFile({
  type,
  version,
  folder,
}: {
  type: WorkStep['type'];
  version: Version;
  folder: Folder | null;
}) {
  const path = version.fileName!;
  // Undefined while looking, null when it is not there.
  const [url, setUrl] = useState<string | null>();

  useEffect(() => {
    if (!folder) {
      return;
    }
    let made: string | null = null;
    let gone = false;
    void readFile(folder, path).then((file) => {
      if (!gone) {
        made = file && URL.createObjectURL(file);
        setUrl(made);
      }
    });
    return () => {
      gone = true;
      if (made) {
        URL.revokeObjectURL(made);
      }
    };
  }, [folder, path]);

  return (
    <div className="space-y-2">
      <p className="break-all text-xs text-muted-foreground">
        {path}
        {version.fileSize != null && ` · ${(version.fileSize / 1024 / 1024).toFixed(1)} MB`}
      </p>
      {folder && url === null && <p className="text-xs text-amber-700">Not found on this PC</p>}
      {folder && url && type === 'IMAGE' && (
        <img src={url} alt={`Version ${version.number}`} className="max-h-64 rounded-md border" />
      )}
      {folder && url && type === 'VIDEO' && (
        <video src={url} controls className="max-h-64 rounded-md border" />
      )}
      {folder && url && type !== 'IMAGE' && type !== 'VIDEO' && (
        <a href={url} download={path.split('/').pop()} className="text-primary underline">
          Open the file
        </a>
      )}
    </div>
  );
}
