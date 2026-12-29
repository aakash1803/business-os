import type { QueryClient } from '@tanstack/react-query';
import {
  tenantContextQueryOptions,
  workspacesQueryOptions,
} from '@/features/workspaces/workspace-query';
import { getErrorMessage, getErrorStatus } from '@/lib/errors';
import type { AuthUser } from '@/types/auth';
import type {
  AddressType,
  CreateCustomerAddressRequest,
  CreateCustomerRequest,
  CreateCustomerTagRequest,
  Customer,
  CustomerAddress,
  CustomerTag,
  CustomerType,
} from '@/types/customer';

export const CUSTOMER_FIELD_LIMITS = {
  displayName: 255,
  firstName: 100,
  lastName: 100,
  email: 320,
  phone: 32,
} as const;

export const ADDRESS_FIELD_LIMITS = {
  label: 100,
  addressLine1: 255,
  addressLine2: 255,
  city: 100,
  state: 100,
  postalCode: 32,
  countryCode: 2,
} as const;

export const NOTE_MAX_LENGTH = 2000;
export const TAG_NAME_MAX_LENGTH = 64;

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+$/;
const COUNTRY_CODE_PATTERN = /^[A-Za-z]{2}$/;
const HEX_COLOR_PATTERN = /^#[0-9A-Fa-f]{6}$/;

export interface CustomerFormValues {
  customerType: CustomerType;
  displayName: string;
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
}

export type CustomerFormErrors = Partial<Record<keyof CustomerFormValues, string>>;

export interface AddressFormValues {
  addressType: AddressType;
  label: string;
  addressLine1: string;
  addressLine2: string;
  city: string;
  state: string;
  postalCode: string;
  countryCode: string;
  isPrimary: boolean;
}

export type AddressFormErrors = Partial<Record<keyof AddressFormValues, string>>;

export interface TagFormValues {
  name: string;
  color: string;
}

export type TagFormErrors = Partial<Record<keyof TagFormValues, string>>;

function normalizeOptional(value: string): string | null {
  const trimmed = value.trim();
  return trimmed.length === 0 ? null : trimmed;
}

export function toCustomerFormValues(customer?: Customer): CustomerFormValues {
  if (!customer) {
    return {
      customerType: 'PERSON',
      displayName: '',
      firstName: '',
      lastName: '',
      email: '',
      phone: '',
    };
  }
  return {
    customerType: customer.customerType,
    // A name that is only the phone number was filled in automatically, so leave it blank.
    displayName: customer.displayName === customer.phone ? '' : customer.displayName,
    firstName: customer.firstName ?? '',
    lastName: customer.lastName ?? '',
    email: customer.email ?? '',
    phone: customer.phone ?? '',
  };
}

export function validateCustomerForm(
  values: CustomerFormValues,
):
  | { valid: true; payload: CreateCustomerRequest }
  | { valid: false; errors: CustomerFormErrors } {
  const errors: CustomerFormErrors = {};
  const displayName = values.displayName.trim();

  if (displayName.length > CUSTOMER_FIELD_LIMITS.displayName) {
    errors.displayName = `Display name must not exceed ${CUSTOMER_FIELD_LIMITS.displayName} characters.`;
  }

  const firstName = values.customerType === 'PERSON' ? normalizeOptional(values.firstName) : null;
  if (firstName !== null && firstName.length > CUSTOMER_FIELD_LIMITS.firstName) {
    errors.firstName = `First name must not exceed ${CUSTOMER_FIELD_LIMITS.firstName} characters.`;
  }

  const lastName = values.customerType === 'PERSON' ? normalizeOptional(values.lastName) : null;
  if (lastName !== null && lastName.length > CUSTOMER_FIELD_LIMITS.lastName) {
    errors.lastName = `Last name must not exceed ${CUSTOMER_FIELD_LIMITS.lastName} characters.`;
  }

  const email = normalizeOptional(values.email);
  if (email !== null) {
    if (email.length > CUSTOMER_FIELD_LIMITS.email) {
      errors.email = `Email must not exceed ${CUSTOMER_FIELD_LIMITS.email} characters.`;
    } else if (!EMAIL_PATTERN.test(email)) {
      errors.email = 'Please enter a valid email address.';
    }
  }

  const phone = normalizeOptional(values.phone);
  if (phone === null) {
    errors.phone = 'Phone number is required.';
  } else if (phone.length > CUSTOMER_FIELD_LIMITS.phone) {
    errors.phone = `Phone must not exceed ${CUSTOMER_FIELD_LIMITS.phone} characters.`;
  }

  if (Object.keys(errors).length > 0) {
    return { valid: false, errors };
  }

  return {
    valid: true,
    payload: {
      customerType: values.customerType,
      displayName,
      firstName,
      lastName,
      email,
      phone,
    },
  };
}

export function toAddressFormValues(address?: CustomerAddress): AddressFormValues {
  if (!address) {
    return {
      addressType: 'HOME',
      label: '',
      addressLine1: '',
      addressLine2: '',
      city: '',
      state: '',
      postalCode: '',
      countryCode: '',
      isPrimary: false,
    };
  }
  return {
    addressType: address.addressType,
    label: address.label ?? '',
    addressLine1: address.addressLine1,
    addressLine2: address.addressLine2 ?? '',
    city: address.city ?? '',
    state: address.state ?? '',
    postalCode: address.postalCode ?? '',
    countryCode: address.countryCode ?? '',
    isPrimary: address.isPrimary,
  };
}

export function validateAddressForm(
  values: AddressFormValues,
):
  | { valid: true; payload: CreateCustomerAddressRequest }
  | { valid: false; errors: AddressFormErrors } {
  const errors: AddressFormErrors = {};

  const addressLine1 = values.addressLine1.trim();
  if (addressLine1.length === 0) {
    errors.addressLine1 = 'Address line 1 is required.';
  } else if (addressLine1.length > ADDRESS_FIELD_LIMITS.addressLine1) {
    errors.addressLine1 = `Address line 1 must not exceed ${ADDRESS_FIELD_LIMITS.addressLine1} characters.`;
  }

  const label = normalizeOptional(values.label);
  if (label !== null && label.length > ADDRESS_FIELD_LIMITS.label) {
    errors.label = `Label must not exceed ${ADDRESS_FIELD_LIMITS.label} characters.`;
  }

  const addressLine2 = normalizeOptional(values.addressLine2);
  if (addressLine2 !== null && addressLine2.length > ADDRESS_FIELD_LIMITS.addressLine2) {
    errors.addressLine2 = `Address line 2 must not exceed ${ADDRESS_FIELD_LIMITS.addressLine2} characters.`;
  }

  const city = normalizeOptional(values.city);
  if (city !== null && city.length > ADDRESS_FIELD_LIMITS.city) {
    errors.city = `City must not exceed ${ADDRESS_FIELD_LIMITS.city} characters.`;
  }

  const state = normalizeOptional(values.state);
  if (state !== null && state.length > ADDRESS_FIELD_LIMITS.state) {
    errors.state = `State must not exceed ${ADDRESS_FIELD_LIMITS.state} characters.`;
  }

  const postalCode = normalizeOptional(values.postalCode);
  if (postalCode !== null && postalCode.length > ADDRESS_FIELD_LIMITS.postalCode) {
    errors.postalCode = `Postal code must not exceed ${ADDRESS_FIELD_LIMITS.postalCode} characters.`;
  }

  const rawCountry = normalizeOptional(values.countryCode);
  let countryCode: string | null = null;
  if (rawCountry !== null) {
    if (!COUNTRY_CODE_PATTERN.test(rawCountry)) {
      errors.countryCode = 'Country code must be a 2-letter ISO code (e.g., IN, US).';
    } else {
      countryCode = rawCountry.toUpperCase();
    }
  }

  if (Object.keys(errors).length > 0) {
    return { valid: false, errors };
  }

  return {
    valid: true,
    payload: {
      addressType: values.addressType,
      label,
      addressLine1,
      addressLine2,
      city,
      state,
      postalCode,
      countryCode,
      isPrimary: values.isPrimary,
    },
  };
}

export function validateNoteContent(
  content: string,
): { valid: true; content: string } | { valid: false; error: string } {
  const trimmed = content.trim();
  if (trimmed.length === 0) {
    return { valid: false, error: 'Note content is required.' };
  }
  if (trimmed.length > NOTE_MAX_LENGTH) {
    return { valid: false, error: `Note must not exceed ${NOTE_MAX_LENGTH} characters.` };
  }
  return { valid: true, content: trimmed };
}

export function toTagFormValues(tag?: CustomerTag): TagFormValues {
  if (!tag) {
    return { name: '', color: '' };
  }
  return {
    name: tag.name,
    color: tag.color ?? '',
  };
}

export function validateTagForm(
  values: TagFormValues,
):
  | { valid: true; payload: CreateCustomerTagRequest }
  | { valid: false; errors: TagFormErrors } {
  const errors: TagFormErrors = {};
  const name = values.name.trim();

  if (name.length === 0) {
    errors.name = 'Tag name is required.';
  } else if (name.length > TAG_NAME_MAX_LENGTH) {
    errors.name = `Tag name must not exceed ${TAG_NAME_MAX_LENGTH} characters.`;
  }

  const rawColor = normalizeOptional(values.color);
  let color: string | null = null;
  if (rawColor !== null) {
    if (!HEX_COLOR_PATTERN.test(rawColor)) {
      errors.color = 'Color must be a valid 6-digit hex code (e.g., #2563EB).';
    } else {
      color = rawColor.toUpperCase();
    }
  }

  if (Object.keys(errors).length > 0) {
    return { valid: false, errors };
  }

  return {
    valid: true,
    payload: {
      name,
      color,
    },
  };
}

export function formatCustomerMutationError(error: unknown, fallback: string): string {
  const status = getErrorStatus(error);
  if (status === 401) {
    return 'Your session has expired. Please sign in again.';
  }
  if (status === 403) {
    return getErrorMessage(error, 'You do not have permission to perform this action.');
  }
  if (status === 404) {
    return getErrorMessage(error, 'The requested customer record could not be found.');
  }
  if (status === 409) {
    return getErrorMessage(error, 'A conflicting record already exists.');
  }
  if (status === 400) {
    return getErrorMessage(error, 'Please review the entered fields and try again.');
  }
  return getErrorMessage(error, fallback);
}

export async function handleCustomerMutationError(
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
      // AuthContext handles expired session transitions cleanly.
    }
  } else if (status === 403 || status === 404) {
    void queryClient.invalidateQueries({
      queryKey: tenantContextQueryOptions(userSub, tenantId).queryKey,
    });
    void queryClient.invalidateQueries({
      queryKey: workspacesQueryOptions(userSub).queryKey,
    });
  }

  return formatCustomerMutationError(error, fallbackMessage);
}
