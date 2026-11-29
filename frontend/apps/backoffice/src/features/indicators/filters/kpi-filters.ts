const dayMs = 86_400_000;
const stockSlotMinutes = 15;
const slotMs = stockSlotMinutes * 60_000;
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const datePattern = /^(?!0000)\d{4}-\d{2}-\d{2}$/;
const slotPattern = /^(?!0000)\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/;

export type FilterValues = Record<string, string>;
export type FilterName = "from" | "to" | "date" | "limit" | "slot" | "variantId" | "before";
export type FilterError = "invalidDate" | "invalidSlot" | "orderRange" | "historyRange"
  | "historyAlignment" | "invalidLimit" | "invalidVariant";
export type FilterErrors = Partial<Record<FilterName, FilterError>>;

export function initialFilters(now = new Date()) {
  const businessDate = new Intl.DateTimeFormat("sv-SE", { timeZone: "Europe/Paris" }).format(now);
  const endOfLastSlot = Math.floor(now.getTime() / slotMs) * slotMs;
  const slotInput = (time: number) => new Date(time).toISOString().slice(0, 16);

  return {
    orders: { from: businessDate, to: businessDate },
    basket: { date: businessDate },
    sales: { date: businessDate, limit: "10" },
    summary: { slot: slotInput(endOfLastSlot - slotMs) },
    history: { variantId: "", from: slotInput(endOfLastSlot - dayMs), before: slotInput(endOfLastSlot) },
  };
}

function civilTime(value: string) {
  if (!datePattern.test(value)) return NaN;
  const date = new Date(`${value}T00:00:00Z`);
  return Number.isFinite(date.getTime()) && date.toISOString().startsWith(`${value}T`)
    ? date.getTime() : NaN;
}

function utcTime(value: string) {
  if (!slotPattern.test(value)) return NaN;
  const date = new Date(`${value}Z`);
  return Number.isFinite(date.getTime()) && date.toISOString().startsWith(`${value}:`)
    ? date.getTime() : NaN;
}

export function validateOrders({ from, to }: FilterValues): FilterErrors {
  const start = civilTime(from);
  const end = civilTime(to);
  if (!Number.isFinite(start)) return { from: "invalidDate" };
  if (!Number.isFinite(end)) return { to: "invalidDate" };
  if (end < start || end - start >= 90 * dayMs) return { to: "orderRange" };
  return {};
}

export function validateDay({ date }: FilterValues): FilterErrors {
  return Number.isFinite(civilTime(date)) ? {} : { date: "invalidDate" };
}

export function validateSales(values: FilterValues): FilterErrors {
  const errors = validateDay(values);
  if (!/^\d+$/.test(values.limit) || Number(values.limit) < 1 || Number(values.limit) > 100) {
    errors.limit = "invalidLimit";
  }
  return errors;
}

export function validateSummary({ slot }: FilterValues): FilterErrors {
  return Number.isFinite(utcTime(slot)) ? {} : { slot: "invalidSlot" };
}

export function validateHistory({ variantId, from, before }: FilterValues): FilterErrors {
  const errors: FilterErrors = {};
  if (!uuid.test(variantId)) errors.variantId = "invalidVariant";

  const start = utcTime(from);
  const end = utcTime(before);
  if (!Number.isFinite(start)) errors.from = "invalidSlot";
  else if (start % slotMs !== 0) errors.from = "historyAlignment";
  if (!Number.isFinite(end)) errors.before = "invalidSlot";
  else if (end % slotMs !== 0) errors.before = "historyAlignment";

  if (!errors.from && !errors.before && (end <= start || end - start > 7 * dayMs)) {
    errors.before = "historyRange";
  }
  return errors;
}
