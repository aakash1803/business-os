import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowLeft } from 'lucide-react';
import { Link, Navigate, useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { teamKeys, teamMemberQueryOptions } from '@/features/team/team-query';
import { formatDateTimeDisplay } from '@/features/team/team-form';
import { EmployeeDetailsFields } from '@/features/workspaces/EmployeeDetailsFields';
import { memberDocumentsQueryOptions } from '@/features/workspaces/onboarding-query';
import { formatTenantRole } from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';
import { aadhaarFileUrl } from '@/services/onboarding-service';
import { updateTeamMemberDetails } from '@/services/team-service';
import type { TenantMember } from '@/types/team';

/** One employee's details, for the owner to view and correct. */
export function TeamMemberPage() {
  const { tenantId, membershipId = '' } = useParams<{ tenantId: string; membershipId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading employee details..."
      errorTitle="Unable to load employee details"
    >
      {(context, { userSub }) =>
        context.role === 'OWNER' ? (
          <MemberView
            key={membershipId}
            tenantId={context.tenantId}
            membershipId={membershipId}
            userSub={userSub}
          />
        ) : (
          <Navigate to={`/workspaces/${context.tenantId}`} replace />
        )
      }
    </TenantWorkspaceBoundary>
  );
}

function MemberView({
  tenantId,
  membershipId,
  userSub,
}: {
  tenantId: string;
  membershipId: string;
  userSub: string | undefined;
}) {
  const memberQuery = useQuery(teamMemberQueryOptions(userSub, tenantId, membershipId));
  const member = memberQuery.data;

  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <Link
        to={`/workspaces/${tenantId}/team`}
        className="inline-flex items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"
      >
        <ArrowLeft className="h-4 w-4" aria-hidden="true" />
        Back to team
      </Link>

      {memberQuery.isError ? (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(memberQuery.error, 'Unable to load this employee.')}
        </p>
      ) : !member ? (
        <p role="status" className="text-sm text-muted-foreground">
          Loading employee details...
        </p>
      ) : (
        <Card>
          <CardHeader className="space-y-1.5">
            <div className="flex flex-wrap items-center gap-2">
              <CardTitle className="text-xl">{member.name?.trim() || member.email}</CardTitle>
              <Badge variant="outline">{formatTenantRole(member.role)}</Badge>
            </div>
            <CardDescription>{member.email}</CardDescription>
          </CardHeader>
          <CardContent>
            {member.details ? (
              <DetailsForm
                tenantId={tenantId}
                membershipId={membershipId}
                userSub={userSub}
                initial={member.details}
              />
            ) : (
              <p className="text-sm text-muted-foreground">
                This employee has not completed onboarding yet. Their details will appear here once
                they do.
              </p>
            )}
          </CardContent>
        </Card>
      )}
      {member && (
        <DocumentsCard tenantId={tenantId} membershipId={membershipId} userSub={userSub} />
      )}
    </div>
  );
}

function DocumentsCard({
  tenantId,
  membershipId,
  userSub,
}: {
  tenantId: string;
  membershipId: string;
  userSub: string | undefined;
}) {
  const query = useQuery(memberDocumentsQueryOptions(userSub, tenantId, membershipId));
  const documents = query.data;

  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-lg">Documents</CardTitle>
      </CardHeader>
      <CardContent className="space-y-3 text-sm">
        {query.isError ? (
          <p role="alert" className="text-destructive">
            {getErrorMessage(query.error, 'Unable to load the documents.')}
          </p>
        ) : !documents ? (
          <p role="status" className="text-muted-foreground">
            Loading...
          </p>
        ) : (
          <>
            <p>
              Aadhaar:{' '}
              {documents.aadhaar ? (
                <a
                  href={aadhaarFileUrl(tenantId, membershipId)}
                  target="_blank"
                  rel="noreferrer"
                  className="font-medium text-primary underline underline-offset-4"
                >
                  View {documents.aadhaar.fileName}
                </a>
              ) : (
                <span className="text-muted-foreground">Not uploaded yet</span>
              )}
            </p>
            {documents.signatures.length === 0 ? (
              <p className="text-muted-foreground">No NDA signed yet.</p>
            ) : (
              <ul className="space-y-1">
                {documents.signatures.map((signature) => (
                  <li key={signature.version}>
                    NDA version {signature.version}, signed by {signature.typedName} on{' '}
                    {formatDateTimeDisplay(signature.signedAt)} from {signature.ipAddress}
                  </li>
                ))}
              </ul>
            )}
          </>
        )}
      </CardContent>
    </Card>
  );
}

function DetailsForm({
  tenantId,
  membershipId,
  userSub,
  initial,
}: {
  tenantId: string;
  membershipId: string;
  userSub: string | undefined;
  initial: NonNullable<TenantMember['details']>;
}) {
  const queryClient = useQueryClient();
  const [values, setValues] = useState(() => ({ ...initial, block: initial.block ?? '', pincode: initial.pincode ?? '' }));

  const save = useMutation({
    mutationFn: () => updateTeamMemberDetails(tenantId, membershipId, values),
    onSuccess: () =>
      queryClient.invalidateQueries({ queryKey: teamKeys.membersRoot(userSub, tenantId) }),
  });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!save.isPending) {
      save.mutate();
    }
  }

  return (
    <form onSubmit={handleSubmit} className="grid grid-cols-1 gap-4 sm:grid-cols-2">
      <EmployeeDetailsFields
        values={values}
        onChange={(next) => {
          save.reset();
          setValues(next);
        }}
      />
      {save.isError && (
        <p role="alert" className="text-sm text-destructive sm:col-span-2">
          {getErrorMessage(save.error, 'Unable to save the details. Please try again.')}
        </p>
      )}
      {save.isSuccess && (
        <p role="status" className="text-sm text-emerald-700 sm:col-span-2">
          Details saved.
        </p>
      )}
      <Button type="submit" className="sm:col-span-2" disabled={save.isPending}>
        {save.isPending ? 'Saving...' : 'Save changes'}
      </Button>
    </form>
  );
}
