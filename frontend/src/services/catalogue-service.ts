import { apiFetch } from '@/services/api-client';
import type {
  BusinessCapability,
  CatalogueCategory,
  CatalogueCategoryStatus,
  CatalogueItem,
  CatalogueItemListParams,
  SaveCatalogueCategoryRequest,
  SaveCatalogueItemRequest,
  TenantCapability,
  UpdateCatalogueCategoryStatusRequest,
  UpdateCatalogueItemAvailabilityRequest,
  UpdateCatalogueItemStatusRequest,
  UpdateTenantCapabilityRequest,
} from '@/types/catalogue';
import type { PageResponse } from '@/types/common';

function capabilitiesBase(tenantId: string): string {
  return `/api/tenants/${encodeURIComponent(tenantId)}/capabilities`;
}

function catalogueBase(tenantId: string): string {
  return `/api/tenants/${encodeURIComponent(tenantId)}/catalogue`;
}

export function listTenantCapabilities(tenantId: string): Promise<TenantCapability[]> {
  return apiFetch<TenantCapability[]>(capabilitiesBase(tenantId));
}

export function updateTenantCapability(
  tenantId: string,
  capability: BusinessCapability,
  input: UpdateTenantCapabilityRequest,
): Promise<TenantCapability> {
  return apiFetch<TenantCapability>(
    `${capabilitiesBase(tenantId)}/${encodeURIComponent(capability)}`,
    {
      method: 'PUT',
      body: JSON.stringify({ enabled: input.enabled }),
    },
  );
}

export function listCatalogueCategories(
  tenantId: string,
  status?: CatalogueCategoryStatus,
): Promise<CatalogueCategory[]> {
  const query = new URLSearchParams();
  if (status) {
    query.set('status', status);
  }
  const queryString = query.toString();
  const base = `${catalogueBase(tenantId)}/categories`;
  return apiFetch<CatalogueCategory[]>(queryString.length > 0 ? `${base}?${queryString}` : base);
}

export function createCatalogueCategory(
  tenantId: string,
  input: SaveCatalogueCategoryRequest,
): Promise<CatalogueCategory> {
  return apiFetch<CatalogueCategory>(`${catalogueBase(tenantId)}/categories`, {
    method: 'POST',
    body: JSON.stringify({
      name: input.name,
      description: input.description,
    }),
  });
}

export function updateCatalogueCategory(
  tenantId: string,
  categoryId: string,
  input: SaveCatalogueCategoryRequest,
): Promise<CatalogueCategory> {
  return apiFetch<CatalogueCategory>(
    `${catalogueBase(tenantId)}/categories/${encodeURIComponent(categoryId)}`,
    {
      method: 'PUT',
      body: JSON.stringify({
        name: input.name,
        description: input.description,
      }),
    },
  );
}

export function updateCatalogueCategoryStatus(
  tenantId: string,
  categoryId: string,
  input: UpdateCatalogueCategoryStatusRequest,
): Promise<CatalogueCategory> {
  return apiFetch<CatalogueCategory>(
    `${catalogueBase(tenantId)}/categories/${encodeURIComponent(categoryId)}/status`,
    {
      method: 'PATCH',
      body: JSON.stringify({ status: input.status }),
    },
  );
}

export function listCatalogueItems(
  tenantId: string,
  params: CatalogueItemListParams = {},
): Promise<PageResponse<CatalogueItem>> {
  const query = new URLSearchParams();
  if (params.page !== undefined) {
    query.set('page', String(params.page));
  }
  if (params.size !== undefined) {
    query.set('size', String(params.size));
  }
  if (params.sort) {
    query.set('sort', params.sort);
  }
  if (params.search && params.search.trim().length > 0) {
    query.set('search', params.search.trim());
  }
  if (params.itemType) {
    query.set('itemType', params.itemType);
  }
  if (params.categoryId) {
    query.set('categoryId', params.categoryId);
  }
  if (params.status) {
    query.set('status', params.status);
  }
  if (params.available !== undefined) {
    query.set('available', String(params.available));
  }

  const queryString = query.toString();
  const base = `${catalogueBase(tenantId)}/items`;
  return apiFetch<PageResponse<CatalogueItem>>(
    queryString.length > 0 ? `${base}?${queryString}` : base,
  );
}

export function getCatalogueItem(tenantId: string, itemId: string): Promise<CatalogueItem> {
  return apiFetch<CatalogueItem>(
    `${catalogueBase(tenantId)}/items/${encodeURIComponent(itemId)}`,
  );
}

export function createCatalogueItem(
  tenantId: string,
  input: SaveCatalogueItemRequest,
): Promise<CatalogueItem> {
  return apiFetch<CatalogueItem>(`${catalogueBase(tenantId)}/items`, {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

export function updateCatalogueItem(
  tenantId: string,
  itemId: string,
  input: SaveCatalogueItemRequest,
): Promise<CatalogueItem> {
  return apiFetch<CatalogueItem>(
    `${catalogueBase(tenantId)}/items/${encodeURIComponent(itemId)}`,
    {
      method: 'PUT',
      body: JSON.stringify(input),
    },
  );
}

export function updateCatalogueItemStatus(
  tenantId: string,
  itemId: string,
  input: UpdateCatalogueItemStatusRequest,
): Promise<CatalogueItem> {
  return apiFetch<CatalogueItem>(
    `${catalogueBase(tenantId)}/items/${encodeURIComponent(itemId)}/status`,
    {
      method: 'PATCH',
      body: JSON.stringify({ status: input.status }),
    },
  );
}

export function updateCatalogueItemAvailability(
  tenantId: string,
  itemId: string,
  input: UpdateCatalogueItemAvailabilityRequest,
): Promise<CatalogueItem> {
  return apiFetch<CatalogueItem>(
    `${catalogueBase(tenantId)}/items/${encodeURIComponent(itemId)}/availability`,
    {
      method: 'PATCH',
      body: JSON.stringify({ available: input.available }),
    },
  );
}
