import { ApiError } from "@flowershop/api-client";

export function RequestError({ error, retry }: { error: unknown; retry: () => void }) {
  let message = "Impossible de charger ces informations. Vérifiez votre connexion et réessayez.";
  if (error instanceof ApiError) {
    if (error.status === 429) message = "Trop de demandes. Patientez un instant avant de réessayer.";
    else if ([502, 503, 504].includes(error.status)) message = "Le catalogue est temporairement indisponible. Réessayez dans quelques instants.";
    else if (error.status === 400) message = "Ces critères ne sont pas acceptés. Vérifiez les filtres ou réinitialisez-les.";
    else if ([401, 403].includes(error.status)) message = "L’accès à ces informations a été refusé.";
  }
  return <div className="catalogue-notice" role="alert">
    <p>{message}</p>
    <button type="button" onClick={retry}>Réessayer</button>
  </div>;
}
