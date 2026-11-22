import type { createApiClient } from "./index";

export interface PromotionInput {
  code: string;
  discountType: "PERCENTAGE" | "FIXED_AMOUNT";
  value: number;
  startDate: string;
  endDate: string;
  active: boolean;
  productIds: string[];
}

export interface Promotion extends PromotionInput {
  promotionId: string;
}

export function createPromotionAdminClient(
  api: ReturnType<typeof createApiClient>,
) {
  const path = "promotion/admin/promotions";

  async function request<T>(suffix: string, method: string, signal?: AbortSignal, body?: PromotionInput) {
    signal?.throwIfAborted();
    const headers = body ? { "Content-Type": "application/json" } : undefined;
    return api.request<T>(path + suffix, {
      method, signal, headers, body: body ? JSON.stringify(body) : undefined,
    });
  }

  async function save(suffix: string, method: "POST" | "PUT", input: PromotionInput) {
    const promotion = await request<Promotion>(suffix, method, undefined, input);
    if (!promotion) throw new Error("Missing promotion response");
    return promotion;
  }

  return {
    async list(signal?: AbortSignal) {
      const promotions = await request<Promotion[]>("", "GET", signal);
      if (!promotions) throw new Error("Missing promotions response");
      return promotions;
    },
    create: (input: PromotionInput) => save("", "POST", input),
    update: (id: string, input: PromotionInput) => save("/" + encodeURIComponent(id), "PUT", input),
    async remove(id: string) {
      await request<void>("/" + encodeURIComponent(id), "DELETE");
    },
  };
}
