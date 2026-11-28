import type { PropsWithChildren } from "react";
// PaymentSheet est natif et ne doit pas être chargé pendant l’export web.
export function StripeProvider({ children }: PropsWithChildren<{ publishableKey: string; urlScheme?: string }>) {
  return <>{children}</>;
}
export function useStripe() {
  const unavailable = async () => ({ error: { code: "Unavailable", message: "Le paiement mobile est disponible dans l’application Android ou iOS." } });
  return { initPaymentSheet: unavailable, presentPaymentSheet: unavailable, handleURLCallback: async () => false };
}
