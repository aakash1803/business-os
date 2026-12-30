import { useQuery } from '@tanstack/react-query';
import { Link, useParams } from 'react-router-dom';
import { Badge } from '@/components/ui/badge';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/features/auth/useAuth';
import { TenantWorkspaceBoundary } from '@/features/customers/TenantWorkspaceBoundary';
import { Avatar } from '@/features/profile/Avatar';
import { myProfileQueryOptions } from '@/features/profile/profile-query';
import { workspacesQueryOptions } from '@/features/workspaces/workspace-query';
import { formatTenantRole, ownsABusiness } from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';
import type { MyProfile, WorkspaceSummary } from '@/types/workspace';

/** The signed-in person's own details. View only. */
export function ProfilePage() {
  const { tenantId } = useParams<{ tenantId: string }>();

  return (
    <TenantWorkspaceBoundary
      tenantId={tenantId}
      loadingMessage="Loading your profile..."
      errorTitle="Unable to load your profile"
    >
      {(context) => <ProfileView business={context} />}
    </TenantWorkspaceBoundary>
  );
}

function ProfileView({ business }: { business: WorkspaceSummary }) {
  const { user } = useAuth();
  const profileQuery = useQuery(myProfileQueryOptions(user?.sub, business.tenantId));
  const profile = profileQuery.data;
  const workspacesQuery = useQuery(workspacesQueryOptions(user?.sub));
  // Only for someone who works in a business but has none of their own.
  const canStartBusiness = workspacesQuery.data && !ownsABusiness(workspacesQuery.data);

  if (profileQuery.isError) {
    return (
      <p role="alert" className="text-sm text-destructive">
        {getErrorMessage(profileQuery.error, 'Unable to load your profile.')}
      </p>
    );
  }
  if (!profile) {
    return (
      <p role="status" className="text-sm text-muted-foreground">
        Loading your profile...
      </p>
    );
  }

  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <Card>
        <CardContent className="flex flex-col items-center gap-3 pt-6 text-center sm:flex-row sm:text-left">
          <Avatar name={profile.fullName} className="h-16 w-16 text-2xl" />
          <div className="min-w-0 space-y-1">
            <h1 className="break-words text-xl font-semibold">{profile.fullName}</h1>
            <p className="break-all text-sm text-muted-foreground">{profile.email}</p>
            <Badge variant="outline">{formatTenantRole(profile.role)}</Badge>
          </div>
        </CardContent>
      </Card>

      <Section
        title="Contact"
        rows={[
          ['Phone number', profile.phone],
          ['Email', profile.email],
        ]}
      />
      <Section
        title={profile.role === 'OWNER' ? 'Business address' : 'Address'}
        rows={addressRows(profile)}
      />
      <Section
        title="Work"
        rows={[
          ['Business', business.name],
          ['Access', formatTenantRole(profile.role)],
          ['Roles', profile.roles?.map((held) => held.name).join(', ') || null],
          [
            'Joined',
            new Date(profile.joinedAt).toLocaleDateString('en-IN', {
              day: 'numeric',
              month: 'long',
              year: 'numeric',
            }),
          ],
        ]}
      />
      {canStartBusiness && (
        <Card>
          <CardContent className="flex flex-col gap-2 pt-6 sm:flex-row sm:items-center sm:justify-between">
            <p className="text-sm text-muted-foreground">Want to run a business of your own?</p>
            <Link
              to="/onboarding"
              className="text-sm font-medium text-primary underline-offset-4 hover:underline"
            >
              Start your own business
            </Link>
          </CardContent>
        </Card>
      )}
    </div>
  );
}

function addressRows(profile: MyProfile): [string, string | null][] {
  const rows: [string, string | null][] = [
    ['Street', profile.address],
    ['City', profile.city],
    ['State', profile.state],
  ];
  if (profile.pincode) {
    rows.push(['Pincode', profile.pincode]);
  }
  return rows;
}

function Section({ title, rows }: { title: string; rows: [string, string | null][] }) {
  return (
    <Card>
      <CardHeader>
        <CardTitle className="text-base">{title}</CardTitle>
      </CardHeader>
      <CardContent>
        <dl className="divide-y">
          {rows.map(([label, value]) => (
            <div key={label} className="grid gap-1 py-2.5 sm:grid-cols-3">
              <dt className="text-sm text-muted-foreground">{label}</dt>
              <dd className="break-words text-sm font-medium sm:col-span-2">
                {value || 'Not provided'}
              </dd>
            </div>
          ))}
        </dl>
      </CardContent>
    </Card>
  );
}
