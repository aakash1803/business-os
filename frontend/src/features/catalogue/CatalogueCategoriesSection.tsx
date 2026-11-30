import { useState } from 'react';
import { useMutation, useQueryClient, type UseQueryResult } from '@tanstack/react-query';
import { AlertCircle, FolderPlus, Loader2, Pencil, RefreshCw } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import {
  formatCatalogueCategoryStatus,
  handleCatalogueMutationError,
  MAX_CATEGORY_DESCRIPTION_LENGTH,
  MAX_CATEGORY_NAME_LENGTH,
  toCategoryFormValues,
  validateCategoryForm,
  type CategoryFormValues,
} from '@/features/catalogue/catalogue-form';
import {
  invalidateCatalogueCategories,
  invalidateCatalogueItems,
} from '@/features/catalogue/catalogue-query';
import { retryWorkspaceQuery } from '@/features/workspaces/workspace-state';
import { getErrorMessage } from '@/lib/errors';
import {
  createCatalogueCategory,
  updateCatalogueCategory,
  updateCatalogueCategoryStatus,
} from '@/services/catalogue-service';
import type { AuthUser } from '@/types/auth';
import type {
  CatalogueCategory,
  CatalogueCategoryStatus,
  SaveCatalogueCategoryRequest,
} from '@/types/catalogue';

interface CatalogueCategoriesSectionProps {
  tenantId: string;
  userSub: string | undefined;
  canManage: boolean;
  categoriesQuery: UseQueryResult<CatalogueCategory[], unknown>;
  refreshUser: () => Promise<AuthUser | null>;
}

export function CatalogueCategoriesSection({
  tenantId,
  userSub,
  canManage,
  categoriesQuery,
  refreshUser,
}: CatalogueCategoriesSectionProps) {
  const queryClient = useQueryClient();
  const [showCreateForm, setShowCreateForm] = useState(false);
  const [editingCategory, setEditingCategory] = useState<CatalogueCategory | null>(null);
  const [formValues, setFormValues] = useState<CategoryFormValues>(() =>
    toCategoryFormValues(),
  );
  const [formError, setFormError] = useState<string | null>(null);
  const [sectionError, setSectionError] = useState<string | null>(null);
  const [pendingStatusId, setPendingStatusId] = useState<string | null>(null);

  const saveMutation = useMutation({
    mutationFn: (payload: SaveCatalogueCategoryRequest) =>
      editingCategory
        ? updateCatalogueCategory(tenantId, editingCategory.id, payload)
        : createCatalogueCategory(tenantId, payload),
    onSuccess: () => {
      setShowCreateForm(false);
      setEditingCategory(null);
      setFormValues(toCategoryFormValues());
      setFormError(null);
      setSectionError(null);
      invalidateCatalogueCategories(queryClient, userSub, tenantId);
      invalidateCatalogueItems(queryClient, userSub, tenantId);
    },
    onError: (error) => {
      void handleCatalogueMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to save category. Please try again.',
      ).then(setFormError);
    },
  });

  const statusMutation = useMutation({
    mutationFn: ({
      categoryId,
      status,
    }: {
      categoryId: string;
      status: CatalogueCategoryStatus;
    }) => updateCatalogueCategoryStatus(tenantId, categoryId, { status }),
    onSuccess: () => {
      setPendingStatusId(null);
      setSectionError(null);
      invalidateCatalogueCategories(queryClient, userSub, tenantId);
      invalidateCatalogueItems(queryClient, userSub, tenantId);
    },
    onError: (error) => {
      setPendingStatusId(null);
      void handleCatalogueMutationError(
        error,
        queryClient,
        userSub,
        tenantId,
        refreshUser,
        'Unable to update category status. Please try again.',
      ).then(setSectionError);
    },
  });

  function openCreateForm() {
    setEditingCategory(null);
    setFormValues(toCategoryFormValues());
    setFormError(null);
    setShowCreateForm(true);
  }

  function openEditForm(category: CatalogueCategory) {
    setShowCreateForm(false);
    setEditingCategory(category);
    setFormValues(toCategoryFormValues(category));
    setFormError(null);
  }

  function closeForm() {
    setShowCreateForm(false);
    setEditingCategory(null);
    setFormError(null);
  }

  function handleFormSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setFormError(null);
    const result = validateCategoryForm(formValues);
    if (!result.valid) {
      setFormError(result.error);
      return;
    }
    saveMutation.mutate(result.payload);
  }

  const categories = categoriesQuery.data ?? [];
  const isFormOpen = showCreateForm || editingCategory !== null;

  return (
    <Card>
      <CardHeader className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div className="space-y-1">
          <CardTitle className="text-lg">Catalogue Categories</CardTitle>
          <CardDescription>
            Organize products and services into reusable tenant categories.
          </CardDescription>
        </div>
        {canManage && !isFormOpen && (
          <Button type="button" variant="outline" size="sm" onClick={openCreateForm}>
            <FolderPlus className="h-4 w-4" aria-hidden="true" />
            New category
          </Button>
        )}
      </CardHeader>

      <CardContent className="space-y-4">
        {sectionError && (
          <div
            className="flex items-start gap-2 rounded-md border border-red-200 bg-red-50 p-3 text-sm text-red-700"
            role="alert"
          >
            <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
            <span>{sectionError}</span>
          </div>
        )}

        {canManage && isFormOpen && (
          <form
            noValidate
            onSubmit={handleFormSubmit}
            className="space-y-3 rounded-md border border-slate-200 bg-slate-50 p-4"
          >
            <div className="flex items-center justify-between gap-2">
              <h3 className="text-sm font-semibold text-slate-900">
                {editingCategory ? `Edit "${editingCategory.name}"` : 'Create category'}
              </h3>
            </div>

            {formError && (
              <div
                className="flex items-start gap-2 rounded-md border border-red-200 bg-red-50 p-2.5 text-sm text-red-700"
                role="alert"
              >
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
                <span>{formError}</span>
              </div>
            )}

            <div className="grid gap-3 sm:grid-cols-2">
              <div className="space-y-1.5">
                <label
                  htmlFor="catalogue-category-name"
                  className="text-sm font-medium text-slate-800"
                >
                  Category name *
                </label>
                <input
                  id="catalogue-category-name"
                  type="text"
                  maxLength={MAX_CATEGORY_NAME_LENGTH}
                  value={formValues.name}
                  onChange={(event) =>
                    setFormValues((prev) => ({ ...prev, name: event.target.value }))
                  }
                  placeholder="e.g., Hair Care or Consultations"
                  className="h-9 w-full rounded-md border border-slate-300 bg-white px-3 text-sm text-slate-900 shadow-xs focus:border-slate-500 focus:outline-none"
                />
              </div>

              <div className="space-y-1.5">
                <label
                  htmlFor="catalogue-category-description"
                  className="text-sm font-medium text-slate-800"
                >
                  Description
                </label>
                <input
                  id="catalogue-category-description"
                  type="text"
                  maxLength={MAX_CATEGORY_DESCRIPTION_LENGTH}
                  value={formValues.description}
                  onChange={(event) =>
                    setFormValues((prev) => ({ ...prev, description: event.target.value }))
                  }
                  placeholder="Optional short description"
                  className="h-9 w-full rounded-md border border-slate-300 bg-white px-3 text-sm text-slate-900 shadow-xs focus:border-slate-500 focus:outline-none"
                />
              </div>
            </div>

            <div className="flex flex-wrap items-center justify-end gap-2">
              <Button
                type="button"
                variant="outline"
                size="sm"
                onClick={closeForm}
                disabled={saveMutation.isPending}
              >
                Cancel
              </Button>
              <Button type="submit" size="sm" disabled={saveMutation.isPending}>
                {saveMutation.isPending ? (
                  <>
                    <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
                    Saving...
                  </>
                ) : editingCategory ? (
                  'Save category'
                ) : (
                  'Create category'
                )}
              </Button>
            </div>
          </form>
        )}

        {categoriesQuery.isPending ||
        (categoriesQuery.isError && categoriesQuery.isFetching) ? (
          <div className="flex items-center gap-2 py-4 text-sm text-slate-600">
            <Loader2 className="h-4 w-4 animate-spin text-slate-500" aria-hidden="true" />
            Loading categories...
          </div>
        ) : categoriesQuery.isError ? (
          <div className="space-y-3 rounded-md border border-red-200 bg-red-50 p-3 text-sm text-red-700" role="alert">
            <p>
              {getErrorMessage(
                categoriesQuery.error,
                'Unable to load catalogue categories.',
              )}
            </p>
            <Button
              type="button"
              variant="outline"
              size="sm"
              onClick={() =>
                void retryWorkspaceQuery(
                  categoriesQuery.error,
                  () => categoriesQuery.refetch({ cancelRefetch: false }),
                  refreshUser,
                )
              }
            >
              <RefreshCw className="h-4 w-4" aria-hidden="true" />
              Retry
            </Button>
          </div>
        ) : categories.length === 0 ? (
          <p className="py-2 text-sm text-slate-600">
            No categories created yet.
            {canManage ? ' Create one to group related products and services.' : ''}
          </p>
        ) : (
          <div className="divide-y divide-slate-200 rounded-md border border-slate-200">
            {categories.map((category) => {
              const isConfirming = pendingStatusId === category.id;
              const nextStatus: CatalogueCategoryStatus =
                category.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';

              return (
                <div
                  key={category.id}
                  className="flex flex-col gap-2 px-4 py-3 sm:flex-row sm:items-center sm:justify-between"
                >
                  <div className="min-w-0 space-y-0.5">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-medium text-slate-900">{category.name}</span>
                      <Badge
                        variant={category.status === 'ACTIVE' ? 'default' : 'outline'}
                        className={
                          category.status === 'ACTIVE'
                            ? 'bg-emerald-600 text-white hover:bg-emerald-600'
                            : 'border-slate-300 text-slate-600'
                        }
                      >
                        {formatCatalogueCategoryStatus(category.status)}
                      </Badge>
                    </div>
                    {category.description && (
                      <p className="text-sm text-slate-600">{category.description}</p>
                    )}
                  </div>

                  {canManage && (
                    <div className="flex shrink-0 flex-wrap items-center gap-2">
                      <Button
                        type="button"
                        variant="ghost"
                        size="sm"
                        onClick={() => openEditForm(category)}
                        disabled={statusMutation.isPending}
                      >
                        <Pencil className="h-3.5 w-3.5" aria-hidden="true" />
                        Edit
                      </Button>

                      {isConfirming ? (
                        <>
                          <Button
                            type="button"
                            size="sm"
                            variant={nextStatus === 'INACTIVE' ? 'destructive' : 'default'}
                            disabled={statusMutation.isPending}
                            onClick={() =>
                              statusMutation.mutate({
                                categoryId: category.id,
                                status: nextStatus,
                              })
                            }
                          >
                            {statusMutation.isPending ? 'Updating...' : 'Confirm'}
                          </Button>
                          <Button
                            type="button"
                            size="sm"
                            variant="outline"
                            disabled={statusMutation.isPending}
                            onClick={() => setPendingStatusId(null)}
                          >
                            Cancel
                          </Button>
                        </>
                      ) : (
                        <Button
                          type="button"
                          variant="outline"
                          size="sm"
                          disabled={statusMutation.isPending}
                          onClick={() => setPendingStatusId(category.id)}
                        >
                          {category.status === 'ACTIVE' ? 'Deactivate' : 'Activate'}
                        </Button>
                      )}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </CardContent>
    </Card>
  );
}
