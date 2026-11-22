import type { ReactNode } from "react";
import { Outlet } from "react-router-dom";
import { useTranslation } from "@flowershop/i18n";
import { AuthControls } from "./AuthControls";
import { useAuth } from "./useAuth";

/** Protection d'affichage ; les autorisations restent vérifiées par les API. */
export function RequireAuth({
  roles = [],
  children,
}: {
  roles?: string[];
  children?: ReactNode;
}) {
  const session = useAuth();
  const { t } = useTranslation();
  if (session.status === "loading")
    return <p role="status">{t("auth.loading")}</p>;
  if (!session.isAuthenticated)
    return (
      <section>
        <h1>{t("auth.required")}</h1>
        <AuthControls />
      </section>
    );
  if (roles.length && !roles.some(session.hasRole))
    return (
      <section>
        <h1>{t("auth.forbidden")}</h1>
        <p>{t("auth.forbiddenDescription")}</p>
      </section>
    );
  return children ?? <Outlet />;
}
