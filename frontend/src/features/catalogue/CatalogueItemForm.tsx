import { useMemo, useState } from 'react';
import { AlertCircle, Loader2 } from 'lucide-react';
import { Link } from 'react-router-dom';
import { Button, buttonVariants } from '@/components/ui/button';
import {
  getCurrencyFractionDigits,
  getPriceInputPlaceholder,
  getPriceInputStep,
  SUPPORTED_CURRENCY_OPTIONS,
} from '@/features/catalogue/catalogue-currency';
import {
  MAX_ITEM_DESCRIPTION_LENGTH,
  MAX_ITEM_NAME_LENGTH,
  MAX_SKU_LENGTH,
  MAX_UNIT_LABEL_LENGTH,
  validateCatalogueItemForm,
  type CatalogueItemFormValues,
} from '@/features/catalogue/catalogue-form';
import type {
  CatalogueCategory,
  CatalogueItemType,
  SaveCatalogueItemRequest,
} from '@/types/catalogue';

interface CatalogueItemFormProps {
  initialValues: CatalogueItemFormValues;
  categories: CatalogueCategory[];
  isEditing: boolean;
  isSubmitting: boolean;
  isItemInactive?: boolean;
  serverError: string | null;
  submitLabel: string;
  cancelTo?: string;
  onCancel?: () => void;
  onSubmit: (payload: SaveCatalogueItemRequest) => void;
}

export function CatalogueItemForm({
  initialValues,
  categories,
  isEditing,
  isSubmitting,
  isItemInactive = false,
  serverError,
  submitLabel,
  cancelTo,
  onCancel,
  onSubmit,
}: CatalogueItemFormProps) {
  const [values, setValues] = useState<CatalogueItemFormValues>(initialValues);
  const [validationError, setValidationError] = useState<string | null>(null);

  const visibleCategories = useMemo(() => {
    const activeCategories = categories.filter((category) => category.status === 'ACTIVE');
    if (!initialValues.categoryId) {
      return activeCategories;
    }
    const alreadyIncluded = activeCategories.some(
      (category) => category.id === initialValues.categoryId,
    );
    if (alreadyIncluded) {
      return activeCategories;
    }
    const selectedInactive = categories.find(
      (category) => category.id === initialValues.categoryId,
    );
    return selectedInactive ? [selectedInactive, ...activeCategories] : activeCategories;
  }, [categories, initialValues.categoryId]);

  const currencyOptions = useMemo(() => {
    const currentCode = values.currencyCode.trim().toUpperCase();
    if (!currentCode) {
      return SUPPORTED_CURRENCY_OPTIONS;
    }
    const exists = SUPPORTED_CURRENCY_OPTIONS.some((opt) => opt.code === currentCode);
    if (exists) {
      return SUPPORTED_CURRENCY_OPTIONS;
    }
    const digits = getCurrencyFractionDigits(currentCode);
    if (digits === null) {
      return SUPPORTED_CURRENCY_OPTIONS;
    }
    return [{ code: currentCode, fractionDigits: digits }, ...SUPPORTED_CURRENCY_OPTIONS];
  }, [values.currencyCode]);

  const selectedCurrencyDigits = values.currencyCode
    ? getCurrencyFractionDigits(values.currencyCode)
    : null;

  function handleTypeChange(nextType: CatalogueItemType) {
    setValidationError(null);
    setValues((prev) => ({
      ...prev,
      itemType: nextType,
    }));
  }

  function handleClearPricing() {
    setValidationError(null);
    setValues((prev) => ({
      ...prev,
      priceAmount: '',
      currencyCode: '',
    }));
  }

  function handleSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setValidationError(null);
    const result = validateCatalogueItemForm(values);
    if (!result.valid) {
      setValidationError(result.error);
      return;
    }
    onSubmit(result.payload);
  }

  const displayedError = validationError ?? serverError;

  return (
    <form noValidate onSubmit={handleSubmit} className="space-y-6">
      {displayedError && (
        <div
          className="flex items-start gap-2 rounded-md border border-red-200 bg-red-50 p-3 text-sm text-red-700"
          role="alert"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <span>{displayedError}</span>
        </div>
      )}

      <div className="space-y-2">
        <span className="block text-sm font-medium text-slate-800">Offering type *</span>
        <div
          className="inline-flex rounded-md border border-slate-300 bg-slate-50 p-1"
          role="radiogroup"
          aria-label="Offering type"
        >
          {(['PRODUCT', 'SERVICE'] as const).map((optionType) => {
            const selected = values.itemType === optionType;
            const label = optionType === 'PRODUCT' ? 'Product' : 'Service';
            return (
              <button
                key={optionType}
                type="button"
                role="radio"
                aria-checked={selected}
                onClick={() => handleTypeChange(optionType)}
                className={
                  selected
                    ? 'rounded px-3 py-1.5 text-sm font-medium bg-white text-slate-900 shadow-xs'
                    : 'rounded px-3 py-1.5 text-sm font-medium text-slate-600 hover:text-slate-900'
                }
              >
                {label}
              </button>
            );
          })}
        </div>
        <p className="text-xs text-slate-500">
          {values.itemType === 'PRODUCT'
            ? 'Products can include an optional SKU code.'
            : 'Services can include an optional estimated duration in minutes.'}
        </p>
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-1.5">
          <label htmlFor="catalogue-item-name" className="text-sm font-medium text-slate-800">
            Name *
          </label>
          <input
            id="catalogue-item-name"
            type="text"
            maxLength={MAX_ITEM_NAME_LENGTH}
            value={values.name}
            onChange={(event) => {
              setValidationError(null);
              setValues((prev) => ({ ...prev, name: event.target.value }));
            }}
            placeholder={
              values.itemType === 'PRODUCT'
                ? 'e.g., Argan Hair Serum'
                : 'e.g., Haircut & Styling'
            }
            className="h-9 w-full rounded-md border border-slate-300 bg-white px-3 text-sm text-slate-900 shadow-xs focus:border-slate-500 focus:outline-none"
          />
        </div>

        <div className="space-y-1.5">
          <label htmlFor="catalogue-item-category" className="text-sm font-medium text-slate-800">
            Category
          </label>
          <select
            id="catalogue-item-category"
            value={values.categoryId}
            onChange={(event) => {
              setValidationError(null);
              setValues((prev) => ({ ...prev, categoryId: event.target.value }));
            }}
            className="h-9 w-full rounded-md border border-slate-300 bg-white px-3 text-sm text-slate-900 shadow-xs focus:border-slate-500 focus:outline-none"
          >
            <option value="">No category</option>
            {visibleCategories.map((category) => (
              <option key={category.id} value={category.id}>
                {category.name}
                {category.status === 'INACTIVE' ? ' (Inactive)' : ''}
              </option>
            ))}
          </select>
        </div>
      </div>

      <div className="space-y-1.5">
        <label
          htmlFor="catalogue-item-description"
          className="text-sm font-medium text-slate-800"
        >
          Description
        </label>
        <textarea
          id="catalogue-item-description"
          rows={3}
          maxLength={MAX_ITEM_DESCRIPTION_LENGTH}
          value={values.description}
          onChange={(event) => {
            setValidationError(null);
            setValues((prev) => ({ ...prev, description: event.target.value }));
          }}
          placeholder="Optional details shown to your team when managing this offering."
          className="w-full rounded-md border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 shadow-xs focus:border-slate-500 focus:outline-none"
        />
      </div>

      {values.itemType === 'PRODUCT' ? (
        <div className="grid gap-4 sm:grid-cols-2">
          <div className="space-y-1.5">
            <label htmlFor="catalogue-item-sku" className="text-sm font-medium text-slate-800">
              SKU (optional)
            </label>
            <input
              id="catalogue-item-sku"
              type="text"
              maxLength={MAX_SKU_LENGTH}
              value={values.sku}
              onChange={(event) => {
                setValidationError(null);
                setValues((prev) => ({ ...prev, sku: event.target.value }));
              }}
              placeholder="e.g., SKU-101"
              className="h-9 w-full rounded-md border border-slate-300 bg-white px-3 text-sm text-slate-900 shadow-xs focus:border-slate-500 focus:outline-none"
            />
          </div>

          <div className="space-y-1.5">
            <label htmlFor="catalogue-item-unit" className="text-sm font-medium text-slate-800">
              Unit label (optional)
            </label>
            <input
              id="catalogue-item-unit"
              type="text"
              maxLength={MAX_UNIT_LABEL_LENGTH}
              value={values.unitLabel}
              onChange={(event) => {
                setValidationError(null);
                setValues((prev) => ({ ...prev, unitLabel: event.target.value }));
              }}
              placeholder="e.g., per bottle, each, box"
              className="h-9 w-full rounded-md border border-slate-300 bg-white px-3 text-sm text-slate-900 shadow-xs focus:border-slate-500 focus:outline-none"
            />
          </div>
        </div>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2">
          <div className="space-y-1.5">
            <label
              htmlFor="catalogue-item-duration"
              className="text-sm font-medium text-slate-800"
            >
              Duration in minutes (optional)
            </label>
            <input
              id="catalogue-item-duration"
              type="text"
              inputMode="numeric"
              value={values.durationMinutes}
              onChange={(event) => {
                setValidationError(null);
                setValues((prev) => ({ ...prev, durationMinutes: event.target.value }));
              }}
              placeholder="e.g., 45"
              className="h-9 w-full rounded-md border border-slate-300 bg-white px-3 text-sm text-slate-900 shadow-xs focus:border-slate-500 focus:outline-none"
            />
          </div>

          <div className="space-y-1.5">
            <label htmlFor="catalogue-item-unit" className="text-sm font-medium text-slate-800">
              Unit label (optional)
            </label>
            <input
              id="catalogue-item-unit"
              type="text"
              maxLength={MAX_UNIT_LABEL_LENGTH}
              value={values.unitLabel}
              onChange={(event) => {
                setValidationError(null);
                setValues((prev) => ({ ...prev, unitLabel: event.target.value }));
              }}
              placeholder="e.g., per session, per visit"
              className="h-9 w-full rounded-md border border-slate-300 bg-white px-3 text-sm text-slate-900 shadow-xs focus:border-slate-500 focus:outline-none"
            />
          </div>
        </div>
      )}

      <div className="space-y-3 rounded-md border border-slate-200 bg-slate-50/70 p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h3 className="text-sm font-semibold text-slate-900">Pricing</h3>
            <p className="text-xs text-slate-600">
              Leave currency and price empty for quote-based or variable pricing.
            </p>
          </div>
          {(values.currencyCode || values.priceAmount) && (
            <Button type="button" variant="ghost" size="sm" onClick={handleClearPricing}>
              Clear price (Quote-based)
            </Button>
          )}
        </div>

        <div className="grid gap-4 sm:grid-cols-2">
          <div className="space-y-1.5">
            <label
              htmlFor="catalogue-item-currency"
              className="text-sm font-medium text-slate-800"
            >
              Currency
            </label>
            <select
              id="catalogue-item-currency"
              value={values.currencyCode}
              onChange={(event) => {
                setValidationError(null);
                setValues((prev) => ({ ...prev, currencyCode: event.target.value }));
              }}
              className="h-9 w-full rounded-md border border-slate-300 bg-white px-3 text-sm text-slate-900 shadow-xs focus:border-slate-500 focus:outline-none"
            >
              <option value="">No currency (Quote / Custom)</option>
              {currencyOptions.map((option) => (
                <option key={option.code} value={option.code}>
                  {option.code} ({option.fractionDigits} decimals)
                </option>
              ))}
            </select>
          </div>

          <div className="space-y-1.5">
            <label htmlFor="catalogue-item-price" className="text-sm font-medium text-slate-800">
              Price amount
            </label>
            <input
              id="catalogue-item-price"
              type="text"
              inputMode="decimal"
              data-step={getPriceInputStep(values.currencyCode)}
              value={values.priceAmount}
              onChange={(event) => {
                setValidationError(null);
                setValues((prev) => ({ ...prev, priceAmount: event.target.value }));
              }}
              placeholder={
                values.currencyCode
                  ? getPriceInputPlaceholder(values.currencyCode)
                  : 'Leave empty for quote'
              }
              className="h-9 w-full rounded-md border border-slate-300 bg-white px-3 text-sm text-slate-900 shadow-xs focus:border-slate-500 focus:outline-none"
            />
            {selectedCurrencyDigits !== null && (
              <p className="text-xs text-slate-500">
                {values.currencyCode} supports up to {selectedCurrencyDigits} decimal places.
              </p>
            )}
          </div>
        </div>
      </div>

      <div className="space-y-1 rounded-md border border-slate-200 p-3">
        <div className="flex items-center gap-2.5">
          <input
            id="catalogue-item-available"
            type="checkbox"
            checked={isItemInactive ? false : values.available}
            disabled={isItemInactive}
            onChange={(event) => {
              setValidationError(null);
              setValues((prev) => ({ ...prev, available: event.target.checked }));
            }}
            className="h-4 w-4 rounded border-slate-300"
          />
          <label
            htmlFor="catalogue-item-available"
            className="text-sm font-medium text-slate-800"
          >
            Available for offering
          </label>
        </div>
        {isItemInactive && (
          <p className="text-xs text-amber-700">
            Inactive offerings cannot be marked available. Activate the offering first.
          </p>
        )}
      </div>

      <div className="flex flex-wrap items-center justify-end gap-2">
        {onCancel ? (
          <Button
            type="button"
            variant="outline"
            onClick={onCancel}
            disabled={isSubmitting}
          >
            Cancel
          </Button>
        ) : cancelTo ? (
          <Link to={cancelTo} className={buttonVariants({ variant: 'outline' })}>
            Cancel
          </Link>
        ) : null}

        <Button type="submit" disabled={isSubmitting}>
          {isSubmitting ? (
            <>
              <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
              {isEditing ? 'Saving...' : 'Creating...'}
            </>
          ) : (
            submitLabel
          )}
        </Button>
      </div>
    </form>
  );
}
