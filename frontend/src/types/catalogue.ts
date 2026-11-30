export type BusinessCapability = 'CATALOGUE';

export interface TenantCapability {
  capability: BusinessCapability;
  label: string;
  description: string;
  enabled: boolean;
  updatedAt: string | null;
}

export interface UpdateTenantCapabilityRequest {
  enabled: boolean;
}

export type CatalogueItemType = 'PRODUCT' | 'SERVICE';

export type CatalogueItemStatus = 'ACTIVE' | 'INACTIVE';

export type CatalogueCategoryStatus = 'ACTIVE' | 'INACTIVE';

export interface CatalogueCategory {
  id: string;
  tenantId: string;
  name: string;
  description: string | null;
  status: CatalogueCategoryStatus;
  createdAt: string;
  updatedAt: string;
}

export interface SaveCatalogueCategoryRequest {
  name: string;
  description: string | null;
}

export interface UpdateCatalogueCategoryStatusRequest {
  status: CatalogueCategoryStatus;
}

export interface CatalogueItem {
  id: string;
  tenantId: string;
  categoryId: string | null;
  itemType: CatalogueItemType;
  name: string;
  description: string | null;
  sku: string | null;
  priceAmount: number | null;
  currencyCode: string | null;
  unitLabel: string | null;
  durationMinutes: number | null;
  available: boolean;
  status: CatalogueItemStatus;
  createdAt: string;
  updatedAt: string;
}

export interface SaveCatalogueItemRequest {
  itemType: CatalogueItemType;
  name: string;
  description: string | null;
  categoryId: string | null;
  sku: string | null;
  priceAmount: number | null;
  currencyCode: string | null;
  unitLabel: string | null;
  durationMinutes: number | null;
  available: boolean;
}

export interface UpdateCatalogueItemStatusRequest {
  status: CatalogueItemStatus;
}

export interface UpdateCatalogueItemAvailabilityRequest {
  available: boolean;
}

export interface CatalogueItemListParams {
  page?: number;
  size?: number;
  sort?: string;
  search?: string;
  itemType?: CatalogueItemType;
  categoryId?: string;
  status?: CatalogueItemStatus;
  available?: boolean;
}
