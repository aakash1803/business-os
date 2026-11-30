export interface SupportedCurrencyOption {
  code: string;
  fractionDigits: 0 | 2 | 3;
}

const EXCLUDED_NON_MONETARY_CODES = new Set([
  'CLF',
  'XAG',
  'XAU',
  'XBA',
  'XBB',
  'XBC',
  'XBD',
  'XDR',
  'XFO',
  'XFU',
  'XPD',
  'XPT',
  'XSU',
  'XTS',
  'XUA',
  'XXX',
]);

const CURATED_CURRENCY_CODES: readonly string[] = [
  'AED',
  'AUD',
  'BHD',
  'BRL',
  'CAD',
  'CHF',
  'CLP',
  'CNY',
  'DKK',
  'EGP',
  'EUR',
  'GBP',
  'HKD',
  'IDR',
  'INR',
  'IQD',
  'JOD',
  'JPY',
  'KES',
  'KRW',
  'KWD',
  'LKR',
  'MXN',
  'MYR',
  'NGN',
  'NOK',
  'NZD',
  'OMR',
  'PHP',
  'PKR',
  'PLN',
  'QAR',
  'SAR',
  'SEK',
  'SGD',
  'THB',
  'TND',
  'TRY',
  'USD',
  'VND',
  'ZAR',
];

function getValidIsoCurrencySet(): Set<string> | null {
  try {
    const intlObj = Intl as unknown as {
      supportedValuesOf?: (key: string) => string[];
    };
    if (typeof intlObj.supportedValuesOf === 'function') {
      return new Set(intlObj.supportedValuesOf('currency').map((c) => c.toUpperCase()));
    }
  } catch {
    // Fallback below if Intl.supportedValuesOf is unavailable.
  }
  return null;
}

const VALID_ISO_CURRENCY_SET = getValidIsoCurrencySet();

export function getCurrencyFractionDigits(rawCode: string): 0 | 2 | 3 | null {
  const code = rawCode.trim().toUpperCase();
  if (!/^[A-Z]{3}$/.test(code) || EXCLUDED_NON_MONETARY_CODES.has(code)) {
    return null;
  }
  if (VALID_ISO_CURRENCY_SET !== null && !VALID_ISO_CURRENCY_SET.has(code)) {
    return null;
  }
  if (VALID_ISO_CURRENCY_SET === null && !CURATED_CURRENCY_CODES.includes(code)) {
    return null;
  }

  try {
    const resolved = new Intl.NumberFormat('en-US', {
      style: 'currency',
      currency: code,
    }).resolvedOptions();
    const digits = resolved.maximumFractionDigits;
    if (digits === 0 || digits === 2 || digits === 3) {
      return digits;
    }
    return null;
  } catch {
    return null;
  }
}

export const SUPPORTED_CURRENCY_OPTIONS: readonly SupportedCurrencyOption[] =
  CURATED_CURRENCY_CODES.map((code) => ({
    code,
    fractionDigits: getCurrencyFractionDigits(code) ?? 2,
  })).sort((a, b) => a.code.localeCompare(b.code));

export function getPriceInputStep(currencyCode: string): string {
  const digits = getCurrencyFractionDigits(currencyCode);
  if (digits === 0) {
    return '1';
  }
  if (digits === 3) {
    return '0.001';
  }
  return '0.01';
}

export function getPriceInputPlaceholder(currencyCode: string): string {
  const digits = getCurrencyFractionDigits(currencyCode);
  if (digits === 0) {
    return '500';
  }
  if (digits === 3) {
    return '1.255';
  }
  return '180.00';
}

export function countNormalizedFractionDigits(rawPrice: string): number | null {
  const trimmed = rawPrice.trim();
  if (!/^\d+(?:\.\d+)?$/.test(trimmed)) {
    return null;
  }
  const dotIndex = trimmed.indexOf('.');
  if (dotIndex === -1) {
    return 0;
  }
  const fractionalPart = trimmed.slice(dotIndex + 1).replace(/0+$/, '');
  return fractionalPart.length;
}

export function formatCataloguePrice(
  priceAmount: number | null,
  currencyCode: string | null,
  unitLabel: string | null = null,
): string {
  if (priceAmount === null || currencyCode === null) {
    return unitLabel ? `Quote (${unitLabel})` : 'Quote / Custom';
  }
  const digits = getCurrencyFractionDigits(currencyCode) ?? 2;
  const formattedNumber = new Intl.NumberFormat('en-US', {
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  }).format(priceAmount);
  const priceText = `${currencyCode} ${formattedNumber}`;
  return unitLabel ? `${priceText} / ${unitLabel}` : priceText;
}
