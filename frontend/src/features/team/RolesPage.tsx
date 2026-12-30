import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import { staffRolesQueryOptions, teamKeys } from '@/features/team/team-query';
import { getErrorMessage } from '@/lib/errors';
import { deleteStaffRole, saveStaffRole } from '@/services/team-service';
import type { StaffRole } from '@/types/team';
import type { Permission } from '@/types/workspace';

const PERMISSIONS: ReadonlyArray<{ value: Permission; label: string }> = [
  { value: 'LEADS_VIEW_ALL', label: "See all leads and the team's progress" },
  { value: 'LEADS_MANAGE', label: 'Upload, generate and assign leads' },
  { value: 'RECORDS_MANAGE', label: 'Manage customers, catalogue and orders' },
  { value: 'REVENUE_VIEW', label: 'View revenue' },
  { value: 'TRAINING_MANAGE', label: 'Set training and see progress' },
  { value: 'TASKS_ASSIGN', label: 'Assign tasks' },
];

export function RolesPage() {
  return <OwnerOnly>{(tenantId, userSub) => <RolesView tenantId={tenantId} userSub={userSub} />}</OwnerOnly>;
}

function RolesView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const roles = useQuery(staffRolesQueryOptions(userSub, tenantId));

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">Roles</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          A role says what an employee may do. Give roles to people when you invite them, or later
          from Team. Without a role they see only their own work.
        </p>
      </div>
      {roles.isError ? (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(roles.error, 'Unable to load roles.')}
        </p>
      ) : !roles.data ? (
        <p role="status" className="text-sm text-muted-foreground">
          Loading roles...
        </p>
      ) : (
        <>
          {roles.data.map((role) => (
            <RoleCard key={role.roleId} tenantId={tenantId} userSub={userSub} role={role} />
          ))}
          {/* A new key after each save empties the form. */}
          <RoleCard key={`new-${roles.data.length}`} tenantId={tenantId} userSub={userSub} />
        </>
      )}
    </div>
  );
}

function RoleCard({
  tenantId,
  userSub,
  role,
}: {
  tenantId: string;
  userSub: string | undefined;
  /** Left out for the form that adds a role. */
  role?: StaffRole;
}) {
  const queryClient = useQueryClient();
  const [name, setName] = useState(role?.name ?? '');
  const [permissions, setPermissions] = useState<Permission[]>(role?.permissions ?? []);
  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: teamKeys.tenantScope(userSub, tenantId) });

  const save = useMutation({
    mutationFn: () =>
      saveStaffRole(tenantId, { roleId: role?.roleId, name: name.trim(), permissions }),
    onSuccess: refresh,
  });
  const remove = useMutation({
    mutationFn: (roleId: string) => deleteStaffRole(tenantId, roleId),
    onSuccess: refresh,
  });
  const failure = save.error ?? remove.error;

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (name.trim() && !save.isPending) {
      save.mutate();
    }
  }

  return (
    <Card>
      <CardContent className="pt-6">
        <form onSubmit={handleSubmit} className="space-y-3">
          <label className="block max-w-sm space-y-1.5 text-sm font-medium">
            {role ? 'Role name' : 'New role'}
            <input
              value={name}
              maxLength={80}
              placeholder="For example, Sales"
              onChange={(event) => setName(event.target.value)}
              className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm font-normal"
            />
          </label>
          <div className="grid gap-2 sm:grid-cols-2">
            {PERMISSIONS.map((option) => (
              <label key={option.value} className="flex items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  checked={permissions.includes(option.value)}
                  onChange={(event) =>
                    setPermissions((current) =>
                      event.target.checked
                        ? [...current, option.value]
                        : current.filter((value) => value !== option.value),
                    )
                  }
                />
                {option.label}
              </label>
            ))}
          </div>
          {failure && (
            <p role="alert" className="text-sm text-destructive">
              {getErrorMessage(failure, 'Unable to save the role.')}
            </p>
          )}
          <div className="flex gap-2">
            <Button type="submit" size="sm" disabled={!name.trim() || save.isPending}>
              {role ? 'Save' : 'Add role'}
            </Button>
            {role && (
              <Button
                type="button"
                size="sm"
                variant="outline"
                disabled={remove.isPending}
                onClick={() => remove.mutate(role.roleId)}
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
