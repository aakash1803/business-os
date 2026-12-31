import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import { TABLE } from '@/components/ui/data-table';
import { OwnerOnly } from '@/features/leads/ProgressPages';
import { staffRolesQueryOptions, teamKeys } from '@/features/team/team-query';
import { getErrorMessage } from '@/lib/errors';
import { deleteStaffRole, saveStaffRole } from '@/services/team-service';
import type { StaffRole } from '@/types/team';
import type { Permission } from '@/types/workspace';

const PERMISSIONS: ReadonlyArray<{ value: Permission; column: string; label: string }> = [
  { value: 'LEADS_VIEW_ALL', column: 'See all leads', label: "See all leads and the team's progress" },
  { value: 'LEADS_MANAGE', column: 'Manage leads', label: 'Upload, generate and assign leads' },
  { value: 'RECORDS_MANAGE', column: 'Manage records', label: 'Manage customers, catalogue and orders' },
  { value: 'REVENUE_VIEW', column: 'View revenue', label: 'View revenue' },
  { value: 'TRAINING_MANAGE', column: 'Manage training', label: 'Set training and see progress' },
  { value: 'TASKS_ASSIGN', column: 'Assign tasks', label: 'Assign tasks' },
];

const withPermission = (current: Permission[], value: Permission, granted: boolean) =>
  granted ? [...current, value] : current.filter((item) => item !== value);

export function RolesPage() {
  return <OwnerOnly>{(tenantId, userSub) => <RolesView tenantId={tenantId} userSub={userSub} />}</OwnerOnly>;
}

/** Reads the roles again. A change stays pending until that is done. */
function useRefreshRoles(tenantId: string, userSub: string | undefined) {
  const queryClient = useQueryClient();
  return () => queryClient.invalidateQueries({ queryKey: teamKeys.tenantScope(userSub, tenantId) });
}

function RolesView({ tenantId, userSub }: { tenantId: string; userSub: string | undefined }) {
  const roles = useQuery(staffRolesQueryOptions(userSub, tenantId));
  // null: the dialog is closed. 'new': adding. Otherwise the role being renamed.
  const [editing, setEditing] = useState<StaffRole | 'new' | null>(null);

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Roles</h1>
          <p className="mt-1 text-sm text-muted-foreground">
            A role says what an employee may do. Give roles to people when you invite them, or later
            from Team. Without a role they see only their own work.
          </p>
        </div>
        <Button type="button" size="sm" onClick={() => setEditing('new')}>
          Add role
        </Button>
      </div>
      {roles.isError ? (
        <p role="alert" className="text-sm text-destructive">
          {getErrorMessage(roles.error, 'Unable to load roles.')}
        </p>
      ) : !roles.data ? (
        <p role="status" className="text-sm text-muted-foreground">
          Loading roles...
        </p>
      ) : roles.data.length === 0 ? (
        <p className="text-sm text-muted-foreground">No roles yet. Add the first one.</p>
      ) : (
        <div className={TABLE.wrap}>
          <table className={TABLE.table}>
            <thead className={TABLE.head}>
              <tr>
                <th scope="col" className={TABLE.th}>
                  Role
                </th>
                {PERMISSIONS.map((option) => (
                  <th
                    key={option.value}
                    scope="col"
                    title={option.label}
                    className={`${TABLE.th} text-center`}
                  >
                    {option.column}
                  </th>
                ))}
                <th scope="col" className={TABLE.th}>
                  <span className="sr-only">Actions</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {roles.data.map((role) => (
                <RoleRow
                  key={role.roleId}
                  tenantId={tenantId}
                  userSub={userSub}
                  role={role}
                  onEdit={() => setEditing(role)}
                />
              ))}
            </tbody>
          </table>
        </div>
      )}
      {editing && (
        <RoleDialog
          tenantId={tenantId}
          userSub={userSub}
          role={editing === 'new' ? undefined : editing}
          onClose={() => setEditing(null)}
        />
      )}
    </div>
  );
}

/** One role. Ticking a box saves it straight away. */
function RoleRow({
  tenantId,
  userSub,
  role,
  onEdit,
}: {
  tenantId: string;
  userSub: string | undefined;
  role: StaffRole;
  onEdit: () => void;
}) {
  const refresh = useRefreshRoles(tenantId, userSub);
  const save = useMutation({
    mutationFn: (permissions: Permission[]) =>
      saveStaffRole(tenantId, { roleId: role.roleId, name: role.name, permissions }),
    onSuccess: refresh,
  });
  const remove = useMutation({
    mutationFn: () => deleteStaffRole(tenantId, role.roleId),
    onSuccess: refresh,
  });
  const permissions = save.isPending ? save.variables : role.permissions;
  const busy = save.isPending || remove.isPending;
  const failure = save.error ?? remove.error;

  return (
    <tr className={TABLE.row}>
      <th scope="row" className={`${TABLE.td} font-medium`}>
        {role.name}
        {failure && (
          <p role="alert" className="text-xs font-normal text-destructive">
            {getErrorMessage(failure, 'Unable to change the role.')}
          </p>
        )}
      </th>
      {PERMISSIONS.map((option) => (
        <td key={option.value} className={`${TABLE.td} text-center`}>
          <input
            type="checkbox"
            aria-label={`${role.name}: ${option.label}`}
            className="h-4 w-4"
            disabled={busy}
            checked={permissions.includes(option.value)}
            onChange={(event) =>
              save.mutate(withPermission(permissions, option.value, event.target.checked))
            }
          />
        </td>
      ))}
      <td className={`${TABLE.td} whitespace-nowrap text-right`}>
        <Button type="button" size="sm" variant="ghost" disabled={busy} onClick={onEdit}>
          Rename
        </Button>
        <Button type="button" size="sm" variant="ghost" disabled={busy} onClick={() => remove.mutate()}>
          Delete
        </Button>
      </td>
    </tr>
  );
}

/** Adds a role, or renames one when it is given. */
function RoleDialog({
  tenantId,
  userSub,
  role,
  onClose,
}: {
  tenantId: string;
  userSub: string | undefined;
  role?: StaffRole;
  onClose: () => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [name, setName] = useState(role?.name ?? '');
  const [permissions, setPermissions] = useState<Permission[]>(role?.permissions ?? []);
  const refresh = useRefreshRoles(tenantId, userSub);
  const save = useMutation({
    mutationFn: () =>
      saveStaffRole(tenantId, { roleId: role?.roleId, name: name.trim(), permissions }),
    onSuccess: async () => {
      await refresh();
      onClose();
    },
  });

  // showModal keeps the focus inside and lets Escape close it.
  useEffect(() => {
    dialog.current?.showModal();
  }, []);

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (name.trim() && !save.isPending) {
      save.mutate();
    }
  }

  return (
    <dialog
      ref={dialog}
      onClose={onClose}
      aria-labelledby="role-dialog-title"
      className="m-auto w-[calc(100%-2rem)] max-w-md rounded-xl border bg-background p-6 shadow-lg backdrop:bg-black/40"
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        <h2 id="role-dialog-title" className="text-lg font-semibold">
          {role ? 'Rename role' : 'Add role'}
        </h2>
        <label className="block space-y-1.5 text-sm font-medium">
          Role name
          <input
            autoFocus
            value={name}
            maxLength={60}
            placeholder="For example, Sales"
            onChange={(event) => setName(event.target.value)}
            className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm font-normal"
          />
        </label>
        {!role && (
          <fieldset className="space-y-2">
            <legend className="mb-2 text-sm font-medium">Permissions</legend>
            {PERMISSIONS.map((option) => (
              <label key={option.value} className="flex items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  checked={permissions.includes(option.value)}
                  onChange={(event) =>
                    setPermissions((current) =>
                      withPermission(current, option.value, event.target.checked),
                    )
                  }
                />
                {option.label}
              </label>
            ))}
          </fieldset>
        )}
        {save.error && (
          <p role="alert" className="text-sm text-destructive">
            {getErrorMessage(save.error, 'Unable to save the role.')}
          </p>
        )}
        <div className="flex justify-end gap-2">
          <Button type="button" size="sm" variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" size="sm" disabled={!name.trim() || save.isPending}>
            Save
          </Button>
        </div>
      </form>
    </dialog>
  );
}
