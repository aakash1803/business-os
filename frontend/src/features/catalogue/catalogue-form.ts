import type { QueryClient } from '@tanstack/react-query';
import {
  countNormalizedFractionDigits,
  getCurrencyFractionDigits,
} from '@/features/catalogue/catalogue-currency';
import {
  tenantContextQueryOptions,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
import { getErrorMessage, getErrorStatus } from '@/lib/errors';
import type { AuthUser } from '@/types/auth';
import type {
  CatalogueCategory,
  CatalogueCategoryStatus,
  CatalogueItem,
  CatalogueItemStatus,
  CatalogueItemType,
  SaveCatalogueCategoryRequest,
  SaveCatalogueItemRequest,
} from '@/types/catalogue';
import { can } from '@/features/workspaces/workspace-state';
import type { TenantRole, WorkspaceSummary } from '@/types/workspace';

export const MAX_CATEGORY_NAME_LENGTH = 64;
export const MAX_CATEGORY_DESCRIPTION_LENGTH = 255;
export const MAX_ITEM_NAME_LENGTH = 160;
export const MAX_ITEM_DESCRIPTION_LENGTH = 2000;
export const MAX_SKU_LENGTH = 64;
export const MAX_UNIT_LABEL_LENGTH = 40;
const MAX_INTEGER_DIGITS = 10;

export interface CategoryFormValues {
  name: string;
  description: string;
}

export interface CatalogueItemFormValues {
  itemType: CatalogueItemType;
  name: string;
  description: string;
  categoryId: string;
  sku: string;
  priceAmount: string;
  currencyCode: string;
  unitLabel: string;
  durationMinutes: string;
  available: boolean;
}

export function canManageCapabilities(role: TenantRole): boolean {
  return role === 'OWNER';
}

export function canManageCatalogue(
  workspace: Pick<WorkspaceSummary, 'role' | 'permissions'>,
): boolean {
  return can(workspace, 'RECORDS_MANAGE');
}

export function toCategoryFormValues(category?: CatalogueCategory | null): CategoryFormValues {
  if (!category) {
    return { name: '', description: '' };
  }
  return {
    name: category.name,
    description: category.description ?? '',
  };
}

export function toCatalogueItemFormValues(item?: CatalogueItem | null): CatalogueItemFormValues {
  if (!item) {
    return {
      itemType: 'PRODUCT',
      name: '',
      description: '',
      categoryId: '',
      sku: '',
      priceAmount: '',
      currencyCode: '',
      unitLabel: '',
      durationMinutes: '',
      available: true,
    };
  }
  return {
    itemType: item.itemType,
    name: item.name,
    description: item.description ?? '',
    categoryId: item.categoryId ?? '',
    sku: item.sku ?? '',
    priceAmount: item.priceAmount !== null ? formatEditablePrice(item.priceAmount, item.currencyCode) : '',
    currencyCode: item.currencyCode ?? '',
    unitLabel: item.unitLabel ?? '',
    durationMinutes: item.durationMinutes !== null ? String(item.durationMinutes) : '',
    available: item.available,
  };
}

function formatEditablePrice(priceAmount: number, currencyCode: string | null): string {
  if (!currencyCode) {
    return String(priceAmount);
  }
  const digits = getCurrencyFractionDigits(currencyCode);
  if (digits === null) {
    return String(priceAmount);
  }
  return priceAmount.toFixed(digits);
}

export function validateCategoryForm(
  values: CategoryFormValues,
): { valid: true; payload: SaveCatalogueCategoryRequest } | { valid: false; error: string } {
  const name = values.name.trim();
  if (!name) {
    return { valid: false, error: 'Category name is required.' };
  }
  if (name.length > MAX_CATEGORY_NAME_LENGTH) {
    return {
      valid: false,
      error: `Category name must not exceed ${MAX_CATEGORY_NAME_LENGTH} characters.`,
    };
  }
  const trimmedDesc = values.description.trim();
  if (trimmedDesc.length > MAX_CATEGORY_DESCRIPTION_LENGTH) {
    return {
      valid: false,
      error: `Category description must not exceed ${MAX_CATEGORY_DESCRIPTION_LENGTH} characters.`,
    };
  }
  return {
    valid: true,
    payload: {
      name,
      description: trimmedDesc.length > 0 ? trimmedDesc : null,
    },
  };
}

export function validateCatalogueItemForm(
  values: CatalogueItemFormValues,
): { valid: true; payload: SaveCatalogueItemRequest } | { valid: false; error: string } {
  const name = values.name.trim();
  if (!name) {
    return { valid: false, error: 'Item name is required.' };
  }
  if (name.length > MAX_ITEM_NAME_LENGTH) {
    return {
      valid: false,
      error: `Item name must not exceed ${MAX_ITEM_NAME_LENGTH} characters.`,
    };
  }

  const trimmedDescription = values.description.trim();
  if (trimmedDescription.length > MAX_ITEM_DESCRIPTION_LENGTH) {
    return {
      valid: false,
      error: `Description must not exceed ${MAX_ITEM_DESCRIPTION_LENGTH} characters.`,
    };
  }

  const trimmedUnit = values.unitLabel.trim();
  if (trimmedUnit.length > MAX_UNIT_LABEL_LENGTH) {
    return {
      valid: false,
      error: `Unit label must not exceed ${MAX_UNIT_LABEL_LENGTH} characters.`,
    };
  }

  let sku: string | null = null;
  let durationMinutes: number | null = null;

  if (values.itemType === 'PRODUCT') {
    const trimmedSku = values.sku.trim();
    if (trimmedSku.length > MAX_SKU_LENGTH) {
      return {
        valid: false,
        error: `SKU must not exceed ${MAX_SKU_LENGTH} characters.`,
      };
    }
    sku = trimmedSku.length > 0 ? trimmedSku : null;
  } else {
    const trimmedDuration = values.durationMinutes.trim();
    if (trimmedDuration.length > 0) {
      if (!/^\d+$/.test(trimmedDuration)) {
        return { valid: false, error: 'Duration must be a positive whole number of minutes.' };
      }
      const parsedDuration = Number(trimmedDuration);
      if (!Number.isSafeInteger(parsedDuration) || parsedDuration <= 0) {
        return { valid: false, error: 'Service duration must be greater than zero minutes.' };
      }
      durationMinutes = parsedDuration;
    }
  }

  const rawPrice = values.priceAmount.trim();
  const rawCurrency = values.currencyCode.trim().toUpperCase();

  if ((rawPrice.length > 0) !== (rawCurrency.length > 0)) {
    return {
      valid: false,
      error: 'Provide both price and currency, or leave both empty for a quote-based offering.',
    };
  }

  let priceAmount: number | null = null;
  let currencyCode: string | null = null;

  if (rawPrice.length > 0 && rawCurrency.length > 0) {
    const allowedDigits = getCurrencyFractionDigits(rawCurrency);
    if (allowedDigits === null) {
      return {
        valid: false,
        error: `Currency "${rawCurrency}" is invalid or unsupported.`,
      };
    }

    const actualScale = countNormalizedFractionDigits(rawPrice);
    if (actualScale === null) {
      return { valid: false, error: 'Enter a valid non-negative price amount.' };
    }

    const integerDigits = (rawPrice.split('.')[0] ?? '').replace(/^0+(?=\d)/, '');
    if (integerDigits.length > MAX_INTEGER_DIGITS) {
      return {
        valid: false,
        error: `Price amount must not exceed ${MAX_INTEGER_DIGITS} integer digits.`,
      };
    }

    if (actualScale > allowedDigits) {
      return {
        valid: false,
        error: `${rawCurrency} supports at most ${allowedDigits} decimal places.`,
      };
    }

    const parsedPrice = Number(rawPrice);
    if (!Number.isFinite(parsedPrice) || parsedPrice < 0) {
      return { valid: false, error: 'Price amount must not be negative.' };
    }

    priceAmount = parsedPrice;
    currencyCode = rawCurrency;
  }

  return {
    valid: true,
    payload: {
      itemType: values.itemType,
      name,
      description: trimmedDescription.length > 0 ? trimmedDescription : null,
      categoryId: values.categoryId.trim() || null,
      sku,
      priceAmount,
      currencyCode,
      unitLabel: trimmedUnit.length > 0 ? trimmedUnit : null,
      durationMinutes,
      available: values.available,
    },
  };
}

export function formatCatalogueItemType(itemType: CatalogueItemType): string {
  return itemType === 'PRODUCT' ? 'Product' : 'Service';
}

export function formatCatalogueItemStatus(status: CatalogueItemStatus): string {
  return status === 'ACTIVE' ? 'Active' : 'Inactive';
}

export function formatCatalogueCategoryStatus(status: CatalogueCategoryStatus): string {
  return status === 'ACTIVE' ? 'Active' : 'Inactive';
}

export async function handleCatalogueMutationError(
  error: unknown,
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
  refreshUser: () => Promise<AuthUser | null>,
  fallbackMessage: string,
): Promise<string> {
  const status = getErrorStatus(error);
  if (status === 401) {
    try {
      await refreshUser();
    } catch {
      // AuthContext handles session expiration cleanly.
    }
    return 'Your session has expired. Please sign in again.';
  }

  if (status === 403 || status === 404) {
    void queryClient.invalidateQueries({
      queryKey: tenantContextQueryOptions(userSub, tenantId).queryKey,
    });
    void queryClient.invalidateQueries({
      queryKey: workspacesQueryOptions(userSub).queryKey,
    });
  }

  if (status === 409) {
    return getErrorMessage(error, 'This action conflicts with the current catalogue state.');
  }
  if (status === 403) {
    return getErrorMessage(error, 'You do not have permission to modify catalogue settings.');
  }
  if (status === 404) {
    return getErrorMessage(error, 'The requested catalogue record could not be found.');
  }
  if (status === 400) {
    return getErrorMessage(error, 'Please review the entered fields and try again.');
  }
  return getErrorMessage(error, fallbackMessage);
}
