const RETURN_PATH_KEY = "eden.backoffice.return-path";
function normalizeBase(base: string) {
  return base.endsWith("/") ? base : `${base}/`;
}
export function safeReturnPath(
  value: string | null,
  origin: string,
  base: string,
): string {
  const root = normalizeBase(base);
  if (!value?.startsWith("/") || value.startsWith("//")) return root;
  try {
    const url = new URL(value, origin);
    if (
      url.origin !== origin ||
      !url.pathname.startsWith(root) ||
      url.pathname === `${root}auth/callback`
    )
      return root;
    return url.pathname + url.search + url.hash;
  } catch {
    return root;
  }
}
export function rememberReturnPath(base: string) {
  try {
    sessionStorage.setItem(
      RETURN_PATH_KEY,
      safeReturnPath(
        location.pathname + location.search + location.hash,
        location.origin,
        base,
      ),
    );
  } catch {
    /* La connexion reste possible sans stockage disponible. */
  }
}
/** À appeler après init Keycloak et avant BrowserRouter. Aucun jeton n'est stocké. */
export function restoreReturnPath(base: string) {
  const root = normalizeBase(base);
  if (location.pathname !== `${root}auth/callback`) return;
  let path: string | null = null;
  try {
    path = sessionStorage.getItem(RETURN_PATH_KEY);
    sessionStorage.removeItem(RETURN_PATH_KEY);
  } catch {
    /* Retour au tableau de bord. */
  }
  history.replaceState(null, "", safeReturnPath(path, location.origin, root));
}
