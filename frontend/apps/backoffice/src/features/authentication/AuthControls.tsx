import { useTranslation } from "@flowershop/i18n";
import { useAuth } from "./useAuth";

export function AuthControls() {
  const { t, i18n } = useTranslation();
  const session = useAuth();
  if (session.status === "loading")
    return <p role="status">{t("auth.loading")}</p>;
  if (session.status === "error")
    return (
      <div className="auth-panel">
        <p role="alert">{t("auth.initializationError")}</p>
        <button type="button" onClick={() => window.location.reload()}>
          {t("auth.retry")}
        </button>
      </div>
    );
  return (
    <div className="auth-panel">
      {session.error && (
        <p role="alert">
          {t(
            session.error === "expired" ? "auth.expired" : "auth.redirectError",
          )}
        </p>
      )}
      {session.isAuthenticated ? (
        <>
          <p>{t("auth.signedInAs", { name: session.username })}</p>
          <button type="button" onClick={() => void session.logout()}>
            {t("auth.logout")}
          </button>
        </>
      ) : (
        <button
          type="button"
          onClick={() =>
            void session.login(i18n.language).catch(() => undefined)
          }
        >
          {t("auth.login")}
        </button>
      )}
    </div>
  );
}
