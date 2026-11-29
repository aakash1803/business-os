import { useState, type FormEvent } from 'react';
import { AlertCircle, Building2, Loader2, User } from 'lucide-react';
import { Button } from '@/components/ui/button';
import {
  toCustomerFormValues,
  validateCustomerForm,
  type CustomerFormErrors,
  type CustomerFormValues,
} from '@/features/customers/customer-form';
import { cn } from '@/lib/utils';
import type { CreateCustomerRequest, Customer, CustomerType } from '@/types/customer';

interface CustomerFormProps {
  mode: 'create' | 'edit';
  initialCustomer?: Customer;
  isSubmitting: boolean;
  submitError: string | null;
  onSubmit: (payload: CreateCustomerRequest) => void;
  onCancel?: () => void;
}

export function CustomerForm({
  mode,
  initialCustomer,
  isSubmitting,
  submitError,
  onSubmit,
  onCancel,
}: CustomerFormProps) {
  const [values, setValues] = useState<CustomerFormValues>(() =>
    toCustomerFormValues(initialCustomer),
  );
  const [errors, setErrors] = useState<CustomerFormErrors>({});

  function updateField<K extends keyof CustomerFormValues>(field: K, value: CustomerFormValues[K]) {
    setValues((prev) => ({ ...prev, [field]: value }));
    if (errors[field] !== undefined) {
      setErrors((prev) => ({ ...prev, [field]: undefined }));
    }
  }

  function handleTypeSelect(customerType: CustomerType) {
    setValues((prev) => ({
      ...prev,
      customerType,
      ...(customerType === 'ORGANIZATION' ? { firstName: '', lastName: '' } : {}),
    }));
    setErrors((prev) => ({ ...prev, firstName: undefined, lastName: undefined }));
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isSubmitting) {
      return;
    }

    const validation = validateCustomerForm(values);
    if (!validation.valid) {
      setErrors(validation.errors);
      return;
    }

    setErrors({});
    onSubmit(validation.payload);
  }

  return (
    <form onSubmit={handleSubmit} noValidate className="space-y-5">
      {submitError !== null && (
        <div
          role="alert"
          className="flex items-start gap-2 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm text-destructive"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <span>{submitError}</span>
        </div>
      )}

      <div className="space-y-2">
        <span className="text-sm font-medium leading-none">Customer Type</span>
        <div className="grid grid-cols-2 gap-3" role="radiogroup" aria-label="Customer Type">
          <button
            type="button"
            role="radio"
            aria-checked={values.customerType === 'PERSON'}
            disabled={isSubmitting}
            onClick={() => handleTypeSelect('PERSON')}
            className={cn(
              'flex items-center gap-2.5 rounded-lg border px-3.5 py-2.5 text-left text-sm font-medium transition-colors',
              values.customerType === 'PERSON'
                ? 'border-primary bg-secondary text-foreground'
                : 'border-input bg-background text-muted-foreground hover:bg-secondary/50',
            )}
          >
            <User className="h-4 w-4 shrink-0" aria-hidden="true" />
            <span>Person</span>
          </button>
          <button
            type="button"
            role="radio"
            aria-checked={values.customerType === 'ORGANIZATION'}
            disabled={isSubmitting}
            onClick={() => handleTypeSelect('ORGANIZATION')}
            className={cn(
              'flex items-center gap-2.5 rounded-lg border px-3.5 py-2.5 text-left text-sm font-medium transition-colors',
              values.customerType === 'ORGANIZATION'
                ? 'border-primary bg-secondary text-foreground'
                : 'border-input bg-background text-muted-foreground hover:bg-secondary/50',
            )}
          >
            <Building2 className="h-4 w-4 shrink-0" aria-hidden="true" />
            <span>Organization</span>
          </button>
        </div>
      </div>

      <div className="space-y-2">
        <label htmlFor="customer-displayName" className="text-sm font-medium leading-none">
          Display Name <span className="text-destructive">*</span>
        </label>
        <input
          id="customer-displayName"
          name="displayName"
          type="text"
          value={values.displayName}
          disabled={isSubmitting}
          aria-invalid={errors.displayName !== undefined}
          aria-describedby={errors.displayName ? 'customer-displayName-error' : undefined}
          placeholder={
            values.customerType === 'PERSON' ? 'e.g., Asha Mehta' : 'e.g., Horizon Studio Pvt Ltd'
          }
          onChange={(event) => updateField('displayName', event.target.value)}
          className={cn(
            'flex h-9 w-full rounded-md border bg-background px-3 py-1 text-sm shadow-xs transition-colors placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:cursor-not-allowed disabled:opacity-50',
            errors.displayName !== undefined ? 'border-destructive' : 'border-input',
          )}
        />
        {errors.displayName !== undefined && (
          <p id="customer-displayName-error" className="text-xs text-destructive">
            {errors.displayName}
          </p>
        )}
      </div>

      {values.customerType === 'PERSON' && (
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <div className="space-y-2">
            <label htmlFor="customer-firstName" className="text-sm font-medium leading-none">
              First Name
            </label>
            <input
              id="customer-firstName"
              name="firstName"
              type="text"
              value={values.firstName}
              disabled={isSubmitting}
              aria-invalid={errors.firstName !== undefined}
              onChange={(event) => updateField('firstName', event.target.value)}
              className={cn(
                'flex h-9 w-full rounded-md border bg-background px-3 py-1 text-sm shadow-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-50',
                errors.firstName !== undefined ? 'border-destructive' : 'border-input',
              )}
            />
            {errors.firstName !== undefined && (
              <p className="text-xs text-destructive">{errors.firstName}</p>
            )}
          </div>
          <div className="space-y-2">
            <label htmlFor="customer-lastName" className="text-sm font-medium leading-none">
              Last Name
            </label>
            <input
              id="customer-lastName"
              name="lastName"
              type="text"
              value={values.lastName}
              disabled={isSubmitting}
              aria-invalid={errors.lastName !== undefined}
              onChange={(event) => updateField('lastName', event.target.value)}
              className={cn(
                'flex h-9 w-full rounded-md border bg-background px-3 py-1 text-sm shadow-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-50',
                errors.lastName !== undefined ? 'border-destructive' : 'border-input',
              )}
            />
            {errors.lastName !== undefined && (
              <p className="text-xs text-destructive">{errors.lastName}</p>
            )}
          </div>
        </div>
      )}

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
        <div className="space-y-2">
          <label htmlFor="customer-email" className="text-sm font-medium leading-none">
            Email
          </label>
          <input
            id="customer-email"
            name="email"
            type="email"
            value={values.email}
            disabled={isSubmitting}
            aria-invalid={errors.email !== undefined}
            aria-describedby={errors.email ? 'customer-email-error' : undefined}
            placeholder="customer@example.com"
            onChange={(event) => updateField('email', event.target.value)}
            className={cn(
              'flex h-9 w-full rounded-md border bg-background px-3 py-1 text-sm shadow-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-50',
              errors.email !== undefined ? 'border-destructive' : 'border-input',
            )}
          />
          {errors.email !== undefined && (
            <p id="customer-email-error" className="text-xs text-destructive">
              {errors.email}
            </p>
          )}
        </div>

        <div className="space-y-2">
          <label htmlFor="customer-phone" className="text-sm font-medium leading-none">
            Phone
          </label>
          <input
            id="customer-phone"
            name="phone"
            type="tel"
            value={values.phone}
            disabled={isSubmitting}
            aria-invalid={errors.phone !== undefined}
            placeholder="+91 98765 43210"
            onChange={(event) => updateField('phone', event.target.value)}
            className={cn(
              'flex h-9 w-full rounded-md border bg-background px-3 py-1 text-sm shadow-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-50',
              errors.phone !== undefined ? 'border-destructive' : 'border-input',
            )}
          />
          {errors.phone !== undefined && (
            <p className="text-xs text-destructive">{errors.phone}</p>
          )}
        </div>
      </div>

      <div className="flex flex-wrap items-center justify-end gap-2 pt-2">
        {onCancel && (
          <Button type="button" variant="outline" onClick={onCancel} disabled={isSubmitting}>
            Cancel
          </Button>
        )}
        <Button type="submit" disabled={isSubmitting}>
          {isSubmitting && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
          {mode === 'create' ? 'Create customer' : 'Save changes'}
        </Button>
      </div>
    </form>
  );
}
