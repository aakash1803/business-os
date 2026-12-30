import { cn } from '@/lib/utils';
import type { CompleteOnboardingRequest } from '@/types/workspace';

const FIELDS: readonly {
  key: keyof CompleteOnboardingRequest;
  label: string;
  maxLength: number;
  autoComplete: string;
  wide?: boolean;
  pattern?: string;
  title?: string;
}[] = [
  { key: 'firstName', label: 'Name', maxLength: 100, autoComplete: 'given-name' },
  { key: 'lastName', label: 'Surname', maxLength: 100, autoComplete: 'family-name' },
  { key: 'address', label: 'Address', maxLength: 255, autoComplete: 'street-address', wide: true },
  { key: 'block', label: 'Block', maxLength: 100, autoComplete: 'address-line2', wide: true },
  { key: 'city', label: 'City', maxLength: 100, autoComplete: 'address-level2' },
  { key: 'state', label: 'State', maxLength: 100, autoComplete: 'address-level1' },
  {
    key: 'pincode',
    label: 'Pincode',
    maxLength: 6,
    autoComplete: 'postal-code',
    wide: true,
    pattern: '[1-9][0-9]{5}',
    title: 'Enter a 6-digit pincode',
  },
  {
    key: 'phone',
    label: 'Phone number',
    maxLength: 10,
    autoComplete: 'tel-national',
    wide: true,
    pattern: '[6-9][0-9]{9}',
    title: 'Enter a 10-digit mobile number',
  },
];

/** The inputs for an employee's details, two to a row. */
export function EmployeeDetailsFields({
  values,
  onChange,
}: {
  values: CompleteOnboardingRequest;
  onChange: (values: CompleteOnboardingRequest) => void;
}) {
  return (
    <>
      {FIELDS.map((field) => (
        <div key={field.key} className={cn('space-y-1.5', field.wide && 'sm:col-span-2')}>
          <label htmlFor={`employee-${field.key}`} className="text-sm font-medium">
            {field.label}
          </label>
          <input
            id={`employee-${field.key}`}
            name={field.key}
            required
            maxLength={field.maxLength}
            pattern={field.pattern}
            title={field.title}
            autoComplete={field.autoComplete}
            value={values[field.key]}
            onChange={(event) => onChange({ ...values, [field.key]: event.target.value })}
            className="flex h-10 w-full rounded-md border border-input bg-background px-3 py-2 text-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          />
        </div>
      ))}
    </>
  );
}
