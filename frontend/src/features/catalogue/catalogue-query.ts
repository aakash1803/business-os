import { queryOptions, type QueryClient } from '@tanstack/react-query';
import { shouldRetryQuery } from '@/lib/errors';
import {
  getCatalogueItem,
  listCatalogueCategories,
  listCatalogueItems,
  listTenantCapabilities,
} from '@/services/catalogue-service';
import type {
  CatalogueCategoryStatus,
  CatalogueItem,
  CatalogueItemListParams,
} from '@/types/catalogue';

export const DEFAULT_CATALOGUE_PAGE_SIZE = 10;
export const DEFAULT_CATALOGUE_SORT = 'name,asc';

export function normalizeCatalogueListParams(params: CatalogueItemListParams = {}) {
  return {
    page: params.page ?? 0,
    size: params.size ?? DEFAULT_CATALOGUE_PAGE_SIZE,
    sort: params.sort ?? DEFAULT_CATALOGUE_SORT,
    search: params.search?.trim() ?? '',
    itemType: params.itemType ?? '',
    categoryId: params.categoryId ?? '',
    status: params.status ?? '',
    available: params.available === undefined ? '' : String(params.available),
  } as const;
}

export const catalogueKeys = {
  capabilities: (userSub?: string | null, tenantId?: string | null) =>
    ['capabilities', userSub ?? null, tenantId ?? null] as const,
  tenantScope: (userSub?: string | null, tenantId?: string | null) =>
    ['catalogue', userSub ?? null, tenantId ?? null] as const,
  categoriesRoot: (userSub?: string | null, tenantId?: string | null) =>
    ['catalogue', userSub ?? null, tenantId ?? null, 'categories'] as const,
  categories: (
    userSub: string | null | undefined,
    tenantId: string | null | undefined,
    status?: CatalogueCategoryStatus,
  ) =>
    ['catalogue', userSub ?? null, tenantId ?? null, 'categories', status ?? 'ALL'] as const,
  itemsRoot: (userSub?: string | null, tenantId?: string | null) =>
    ['catalogue', userSub ?? null, tenantId ?? null, 'items'] as const,
  items: (
    userSub: string | null | undefined,
    tenantId: string | null | undefined,
    params: CatalogueItemListParams = {},
  ) =>
    [
      'catalogue',
      userSub ?? null,
      tenantId ?? null,
      'items',
      normalizeCatalogueListParams(params),
    ] as const,
  item: (
    userSub: string | null | undefined,
    tenantId: string | null | undefined,
    itemId: string | null | undefined,
  ) =>
    ['catalogue', userSub ?? null, tenantId ?? null, 'item', itemId ?? null] as const,
};

export function tenantCapabilitiesQueryOptions(
  userSub?: string | null,
  tenantId?: string | null,
) {
  return queryOptions({
    queryKey: catalogueKeys.capabilities(userSub, tenantId),
    queryFn: () => {
      if (!tenantId) {
        return Promise.reject(new Error('Tenant ID is required'));
      }
      return listTenantCapabilities(tenantId);
    },
    enabled: Boolean(userSub && tenantId),
    retry: shouldRetryQuery,
  });
}

export function catalogueCategoriesQueryOptions(
  userSub: string | null | undefined,
  tenantId: string | null | undefined,
  status?: CatalogueCategoryStatus,
  enabled = true,
) {
  return queryOptions({
    queryKey: catalogueKeys.categories(userSub, tenantId, status),
    queryFn: () => {
      if (!tenantId) {
        return Promise.reject(new Error('Tenant ID is required'));
      }
      return listCatalogueCategories(tenantId, status);
    },
    enabled: Boolean(userSub && tenantId && enabled),
    retry: shouldRetryQuery,
  });
}

export function catalogueItemsQueryOptions(
  userSub: string | null | undefined,
  tenantId: string | null | undefined,
  params: CatalogueItemListParams = {},
  enabled = true,
) {
  const normalized = normalizeCatalogueListParams(params);
  return queryOptions({
    queryKey: catalogueKeys.items(userSub, tenantId, params),
    queryFn: () => {
      if (!tenantId) {
        return Promise.reject(new Error('Tenant ID is required'));
      }
      return listCatalogueItems(tenantId, {
        page: normalized.page,
        size: normalized.size,
        sort: normalized.sort,
        search: normalized.search || undefined,
        itemType: normalized.itemType || undefined,
        categoryId: normalized.categoryId || undefined,
        status: normalized.status || undefined,
        available: params.available,
      });
    },
    enabled: Boolean(userSub && tenantId && enabled),
    retry: shouldRetryQuery,
  });
}

export function catalogueItemDetailQueryOptions(
  userSub: string | null | undefined,
  tenantId: string | null | undefined,
  itemId: string | null | undefined,
  enabled = true,
) {
  return queryOptions({
    queryKey: catalogueKeys.item(userSub, tenantId, itemId),
    queryFn: () => {
      if (!tenantId || !itemId) {
        return Promise.reject(new Error('Tenant ID and item ID are required'));
      }
      return getCatalogueItem(tenantId, itemId);
    },
    enabled: Boolean(userSub && tenantId && itemId && enabled),
    retry: shouldRetryQuery,
  });
}

export function invalidateTenantCapabilities(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
): void {
  void queryClient.invalidateQueries({
    queryKey: catalogueKeys.capabilities(userSub, tenantId),
  });
  void queryClient.invalidateQueries({
    queryKey: catalogueKeys.tenantScope(userSub, tenantId),
  });
}

export function invalidateCatalogueCategories(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
): void {
  void queryClient.invalidateQueries({
    queryKey: catalogueKeys.categoriesRoot(userSub, tenantId),
  });
}

export function invalidateCatalogueItems(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
): void {
  void queryClient.invalidateQueries({
    queryKey: catalogueKeys.itemsRoot(userSub, tenantId),
  });
}

export function syncCatalogueItemAfterSave(
  queryClient: QueryClient,
  userSub: string | undefined,
  tenantId: string,
  item: CatalogueItem,
): void {
  queryClient.setQueryData(catalogueKeys.item(userSub, tenantId, item.id), item);
  invalidateCatalogueItems(queryClient, userSub, tenantId);
}
