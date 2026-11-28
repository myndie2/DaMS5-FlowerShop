import type { CatalogueClient } from "@flowershop/api-client";
import { useNavigate, useSearchParams } from "react-router-dom";
import { HomePage } from "./features/home/HomePage";
import { Catalogue } from "./features/catalogue/Catalogue";
import { AccountPage, type UserFeatureClient } from "./features/account/AccountPage";
import { getUserApiClient } from "./lib/api";
import { useEffect } from "react";
import { useTranslation } from "@flowershop/i18n";
import { OrdersPage } from "./features/orders/OrdersPage";
import { CartPage } from "./features/cart/CartPage";
import { useAuth } from "./lib/auth";

export function App({
  client,
  userClient,
}: {
  client: CatalogueClient;
  userClient?: UserFeatureClient;
}) {
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const session = useAuth();
  const { i18n } = useTranslation();
  const catalogue = params.get("view") === "catalogue";
  const orders = params.get("view") === "orders";
  useEffect(() => {
    if (session.isAuthenticated && sessionStorage.getItem("eden-open-catalogue-after-login") === "1") {
      sessionStorage.removeItem("eden-open-catalogue-after-login");
      navigate("?view=catalogue", { replace: true });
    }
  }, [session.isAuthenticated, navigate]);
  useEffect(() => { document.documentElement.lang = catalogue ? i18n.language : "fr"; }, [catalogue, i18n.language]);
  if (catalogue) return <Catalogue client={client} />;
  if (params.get("view") === "account") return <AccountPage client={userClient ?? getUserApiClient()} />;
  if (params.get("view") === "cart") return <CartPage />;
  if (orders) return <OrdersPage />;
  return <HomePage />;
}