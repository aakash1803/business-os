import type { StaffRole } from '@/types/team';

/** Tick the roles one person holds. */
export function RolePicker({
  roles,
  selected,
  disabled,
  label,
  onChange,
}: {
  roles: readonly StaffRole[];
  selected: readonly string[];
  disabled?: boolean;
  label: string;
  onChange: (roleIds: string[]) => void;
}) {
  return (
    <fieldset className="flex flex-wrap items-center gap-x-4 gap-y-1.5" disabled={disabled}>
      <legend className="sr-only">{label}</legend>
      {roles.map((role) => (
        <label key={role.roleId} className="flex items-center gap-1.5 text-xs text-slate-700">
          <input
            type="checkbox"
            checked={selected.includes(role.roleId)}
            onChange={(event) =>
              onChange(
                event.target.checked
                  ? [...selected, role.roleId]
                  : selected.filter((id) => id !== role.roleId),
              )
            }
          />
          {role.name}
        </label>
      ))}
    </fieldset>
  );
}
