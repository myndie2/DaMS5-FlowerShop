import { ApiError, type createApiClient } from "@flowershop/api-client";

export const orderStatuses = ["PAID", "CANCELLED", "EXPIRED", "PENDING_PAYMENT", "PENDING_STOCK"] as const;

interface DailyOrders {
  businessDate: string;
  totalOrders: number | null;
  countsByStatus: Partial<Record<(typeof orderStatuses)[number], number>>;
  paymentRatePercent: number | null;
  expirationRatePercent: number | null;
  refreshedAt: string | null;
}

interface AverageBasketResult {
  businessDate: string;
  refreshedAt: string | null;
  baskets: {
    businessDate: string;
    currency: string;
    paidOrderCount: number;
    itemsTotalCents: number;
    averageBasketCents: number;
  }[];
}

interface SalesResult {
  refreshedAt: string;
  ranking: {
    businessDate: string;
    products: { productId: string; label: string; quantity: number }[];
    variants: { variantId: string; productId: string; sku: string; label: string; quantity: number }[];
  };
}

interface StockSummary {
  slotStart: string;
  observedAt: string;
  availableCount: number;
  lowStockCount: number;
  unavailableCount: number;
  notInitializedCount: number;
  unavailableRatePercent: number | null;
}

export interface StockPoint {
  slotStart: string;
  snapshotPresent: boolean;
  observedAt: string | null;
  state: "AVAILABLE" | "LOW_STOCK" | "UNAVAILABLE" | "NOT_INITIALIZED" | null;
  quantity: number | null;
}

export function createKpiClient(transport: ReturnType<typeof createApiClient>) {
  async function get<T>(path: string, params: Record<string, string>, signal: AbortSignal): Promise<T> {
    const data = await transport.request<T>(`kpi/admin/${path}?${new URLSearchParams(params)}`, {
      method: "GET",
      signal,
    });
    if (data === undefined) throw new Error("KPI endpoint returned no JSON body.");
    return data;
  }

  async function readSnapshot<T>(path: string, params: Record<string, string>, signal: AbortSignal) {
    try {
      return await get<T>(path, params, signal);
    } catch (error) {
      if (error instanceof ApiError && error.status === 404) return null;
      throw error;
    }
  }

  return {
    dailyOrders: ({ from, to }: Record<string, string>, signal: AbortSignal) =>
      get<DailyOrders[]>("orders/daily", { from, to }, signal),
    averageBasket: ({ date }: Record<string, string>, signal: AbortSignal) =>
      get<AverageBasketResult>("orders/average-basket", { date }, signal),
    topSales: ({ date, limit }: Record<string, string>, signal: AbortSignal) =>
      readSnapshot<SalesResult>("sales/top", { date, limit }, signal),
    stockSummary: ({ slot }: Record<string, string>, signal: AbortSignal) =>
      readSnapshot<StockSummary>("stocks/summary", { slot: toInstant(slot) }, signal),
    stockHistory: ({ variantId, from, before }: Record<string, string>, signal: AbortSignal) =>
      get<StockPoint[]>(`stocks/variants/${encodeURIComponent(variantId)}/history`, {
        from: toInstant(from),
        before: toInstant(before),
      }, signal),
  };
}

function toInstant(utcDateTime: string) {
  return new Date(`${utcDateTime}Z`).toISOString();
}
