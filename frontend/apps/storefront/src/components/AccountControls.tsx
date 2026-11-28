import { useAuth } from "../lib/auth";

export function AccountControls() {
  const session = useAuth();
  return (
    <div className="account-controls">
      {session.status === "loading" ? (
        <span role="status">Connexion…</span>
      ) : session.status === "error" ? (
        <>
          <p role="alert">
            Connexion indisponible. Vous pouvez continuer à découvrir EDEN.
          </p>
          <button
            className="header-link"
            type="button"
            onClick={() => window.location.reload()}
          >
            Réessayer
          </button>
        </>
      ) : (
        <>
          {session.error && (
            <p role="alert">
              Votre connexion doit être renouvelée. Veuillez réessayer.
            </p>
          )}
          {session.isAuthenticated ? (
            <>
              <a className="account-name" href="?view=account">
                {session.username}
              </a>
              {session.isAdmin && (
                <span className="role-badge" aria-label="Rôle administrateur">
                  ADMIN
                </span>
              )}
              <button
                className="header-link"
                type="button"
                onClick={() => void session.logout()}
              >
                Se déconnecter
              </button>
            </>
          ) : (
            <button
              className="header-login"
              type="button"
              onClick={() => void session.login().catch(() => undefined)}
            >
              Se connecter <span aria-hidden="true">↗</span>
            </button>
          )}
        </>
      )}
    </div>
  );
}
