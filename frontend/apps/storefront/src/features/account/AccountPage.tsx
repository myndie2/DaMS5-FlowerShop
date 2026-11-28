import "./account.css";
import { useCallback, useEffect, useState, type FormEvent } from "react";
import {
  ApiError,
  type AddressRequest,
  type AddressResponse,
  type UserProfileRequest,
  type UserProfileResponse,
  type createUserClient,
} from "@flowershop/api-client";
import { useAuth } from "../../lib/auth";

export type UserFeatureClient = ReturnType<typeof createUserClient>;

const EMPTY_PROFILE: UserProfileRequest = {
  firstName: "",
  lastName: "",
  email: "",
  phone: "",
};

const EMPTY_ADDRESS: AddressRequest = {
  address: "",
  addressLine2: "",
  postalCode: "",
  city: "",
  country: "",
};

function formatErrorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiError) {
    if (error.status === 401 || error.status === 403) {
      return "Session expirée ou accès non autorisé. Veuillez vous reconnecter.";
    }
    if (error.status === 404) {
      return "Ressource introuvable.";
    }
    return `${fallback} (HTTP ${error.status}).`;
  }
  if (error instanceof Error && error.message) {
    return error.message;
  }
  return fallback;
}

export function AccountPage({ client }: { client: UserFeatureClient }) {
  const session = useAuth();
  const [loading, setLoading] = useState(true);
  const [profileMissing, setProfileMissing] = useState(false);
  const [profileForm, setProfileForm] = useState<UserProfileRequest>(EMPTY_PROFILE);
  const [savedProfile, setSavedProfile] = useState<UserProfileResponse | null>(null);
  const [addresses, setAddresses] = useState<AddressResponse[]>([]);
  const [addressForm, setAddressForm] = useState<AddressRequest>(EMPTY_ADDRESS);
  const [editingAddressId, setEditingAddressId] = useState<string | null>(null);
  const [submittingProfile, setSubmittingProfile] = useState(false);
  const [submittingAddress, setSubmittingAddress] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [statusMessage, setStatusMessage] = useState<string | null>(null);

  const loadAccountData = useCallback(
    async (signal?: AbortSignal) => {
      setLoading(true);
      setErrorMessage(null);
      try {
        const addressList = await client.listAddresses(signal);
        if (signal?.aborted) return;
        setAddresses(addressList);

        try {
          const profile = await client.getProfile(signal);
          if (signal?.aborted) return;
          setSavedProfile(profile);
          setProfileMissing(false);
          setProfileForm({
            firstName: profile.firstName,
            lastName: profile.lastName,
            email: profile.email,
            phone: profile.phone,
          });
        } catch (err) {
          if (signal?.aborted) return;
          if (err instanceof ApiError && err.status === 404) {
            setSavedProfile(null);
            setProfileMissing(true);
            setProfileForm(EMPTY_PROFILE);
          } else {
            throw err;
          }
        }
      } catch (err) {
        if (!signal?.aborted) {
          setErrorMessage(
            formatErrorMessage(err, "Impossible de charger votre compte."),
          );
        }
      } finally {
        if (!signal?.aborted) {
          setLoading(false);
        }
      }
    },
    [client],
  );

  useEffect(() => {
    if (!session.isAuthenticated) {
      setLoading(false);
      return;
    }
    const controller = new AbortController();
    void loadAccountData(controller.signal);
    return () => controller.abort();
  }, [session.isAuthenticated, loadAccountData]);

  if (session.status === "loading") {
    return (
      <main className="account-page">
        <p role="status">Vérification de la session…</p>
      </main>
    );
  }

  if (!session.isAuthenticated) {
    return (
      <main className="account-page">
        <h1>Mon compte</h1>
        <p>Connectez-vous pour consulter votre profil et gérer vos adresses.</p>
        <button
          type="button"
          onClick={() => void session.login().catch(() => undefined)}
        >
          Se connecter
        </button>
      </main>
    );
  }

  async function handleProfileSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmittingProfile(true);
    setErrorMessage(null);
    setStatusMessage(null);
    try {
      const payload: UserProfileRequest = {
        firstName: profileForm.firstName.trim(),
        lastName: profileForm.lastName.trim(),
        email: profileForm.email.trim(),
        phone: profileForm.phone.trim(),
      };
      const result = profileMissing
        ? await client.createProfile(payload)
        : await client.updateProfile(payload);
      setSavedProfile(result);
      setProfileMissing(false);
      setProfileForm({
        firstName: result.firstName,
        lastName: result.lastName,
        email: result.email,
        phone: result.phone,
      });
      setStatusMessage(
        profileMissing ? "Profil créé." : "Profil mis à jour.",
      );
    } catch (err) {
      setErrorMessage(
        formatErrorMessage(err, "Échec de l'enregistrement du profil."),
      );
    } finally {
      setSubmittingProfile(false);
    }
  }

  async function handleAddressSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (
      !addressForm.address.trim() ||
      !addressForm.postalCode.trim() ||
      !addressForm.city.trim() ||
      !addressForm.country.trim()
    ) {
      setErrorMessage(
        "Veuillez renseigner l'adresse, le code postal, la ville et le pays.",
      );
      return;
    }

    setSubmittingAddress(true);
    setErrorMessage(null);
    setStatusMessage(null);
    try {
      const trimmedLine2 = addressForm.addressLine2?.trim();
      const payload: AddressRequest = {
        address: addressForm.address.trim(),
        ...(trimmedLine2 ? { addressLine2: trimmedLine2 } : {}),
        postalCode: addressForm.postalCode.trim(),
        city: addressForm.city.trim(),
        country: addressForm.country.trim(),
      };

      if (editingAddressId) {
        const updated = await client.updateAddress(editingAddressId, payload);
        setAddresses((prev) =>
          prev.map((item) => (item.id === editingAddressId ? updated : item)),
        );
        setEditingAddressId(null);
        setAddressForm(EMPTY_ADDRESS);
        setStatusMessage("Adresse mise à jour.");
      } else {
        const created = await client.addAddress(payload);
        setAddresses((prev) => [...prev, created]);
        setAddressForm(EMPTY_ADDRESS);
        setStatusMessage("Adresse ajoutée.");
      }
    } catch (err) {
      setErrorMessage(
        formatErrorMessage(err, "Échec de l'enregistrement de l'adresse."),
      );
    } finally {
      setSubmittingAddress(false);
    }
  }

  function startEditAddress(item: AddressResponse) {
    setEditingAddressId(item.id);
    setAddressForm({
      address: item.address,
      addressLine2: item.addressLine2 ?? "",
      postalCode: item.postalCode,
      city: item.city,
      country: item.country,
    });
    setErrorMessage(null);
    setStatusMessage(null);
  }

  async function handleDeleteAddress(id: string) {
    setErrorMessage(null);
    setStatusMessage(null);
    try {
      await client.deleteAddress(id);
      setAddresses((prev) => prev.filter((item) => item.id !== id));
      if (editingAddressId === id) {
        setEditingAddressId(null);
        setAddressForm(EMPTY_ADDRESS);
      }
      setStatusMessage("Adresse supprimée.");
    } catch (err) {
      setErrorMessage(
        formatErrorMessage(err, "Impossible de supprimer l'adresse."),
      );
    }
  }

  return (
    <main className="account-page">
      <h1>Mon compte</h1>

      {loading && <p role="status">Chargement de votre compte…</p>}
      {errorMessage && <p role="alert">{errorMessage}</p>}
      {statusMessage && <p role="status">{statusMessage}</p>}

      {!loading && (
        <>
          <section aria-labelledby="profile-heading">
            <h2 id="profile-heading">Profil utilisateur</h2>
            {savedProfile && (
              <p>
                {savedProfile.firstName} {savedProfile.lastName} — {savedProfile.email}
              </p>
            )}
            <form onSubmit={(e) => void handleProfileSubmit(e)}>
              <label>
                Prénom
                <input
                  type="text"
                  value={profileForm.firstName}
                  onChange={(e) =>
                    setProfileForm((prev) => ({ ...prev, firstName: e.target.value }))
                  }
                  required
                />
              </label>
              <label>
                Nom
                <input
                  type="text"
                  value={profileForm.lastName}
                  onChange={(e) =>
                    setProfileForm((prev) => ({ ...prev, lastName: e.target.value }))
                  }
                  required
                />
              </label>
              <label>
                E-mail
                <input
                  type="email"
                  value={profileForm.email}
                  onChange={(e) =>
                    setProfileForm((prev) => ({ ...prev, email: e.target.value }))
                  }
                  required
                />
              </label>
              <label>
                Téléphone
                <input
                  type="tel"
                  value={profileForm.phone}
                  onChange={(e) =>
                    setProfileForm((prev) => ({ ...prev, phone: e.target.value }))
                  }
                  required
                />
              </label>
              <button type="submit" disabled={submittingProfile}>
                {profileMissing ? "Créer le profil" : "Enregistrer le profil"}
              </button>
            </form>
          </section>

          <section aria-labelledby="addresses-heading">
            <h2 id="addresses-heading">Mes adresses</h2>

            {addresses.length === 0 ? (
              <p>Aucune adresse enregistrée.</p>
            ) : (
              <ul>
                {addresses.map((item) => (
                  <li key={item.id}>
                    <div>
                      <strong>{item.address}</strong>
                      {item.addressLine2 ? `, ${item.addressLine2}` : ""}
                      <div>
                        {item.postalCode} {item.city}, {item.country}
                      </div>
                    </div>
                    <button type="button" onClick={() => startEditAddress(item)}>
                      Modifier
                    </button>
                    <button
                      type="button"
                      onClick={() => void handleDeleteAddress(item.id)}
                    >
                      Supprimer
                    </button>
                  </li>
                ))}
              </ul>
            )}

            <form onSubmit={(e) => void handleAddressSubmit(e)}>
              <h3>{editingAddressId ? "Modifier l'adresse" : "Ajouter une adresse"}</h3>
              <label>
                Adresse
                <input
                  type="text"
                  value={addressForm.address}
                  onChange={(e) =>
                    setAddressForm((prev) => ({ ...prev, address: e.target.value }))
                  }
                  required
                />
              </label>
              <label>
                Complément d'adresse
                <input
                  type="text"
                  value={addressForm.addressLine2 ?? ""}
                  onChange={(e) =>
                    setAddressForm((prev) => ({ ...prev, addressLine2: e.target.value }))
                  }
                />
              </label>
              <label>
                Code postal
                <input
                  type="text"
                  value={addressForm.postalCode}
                  onChange={(e) =>
                    setAddressForm((prev) => ({ ...prev, postalCode: e.target.value }))
                  }
                  required
                />
              </label>
              <label>
                Ville
                <input
                  type="text"
                  value={addressForm.city}
                  onChange={(e) =>
                    setAddressForm((prev) => ({ ...prev, city: e.target.value }))
                  }
                  required
                />
              </label>
              <label>
                Pays
                <input
                  type="text"
                  value={addressForm.country}
                  onChange={(e) =>
                    setAddressForm((prev) => ({ ...prev, country: e.target.value }))
                  }
                  required
                />
              </label>
              <button type="submit" disabled={submittingAddress}>
                {editingAddressId ? "Mettre à jour l'adresse" : "Ajouter l'adresse"}
              </button>
              {editingAddressId && (
                <button
                  type="button"
                  onClick={() => {
                    setEditingAddressId(null);
                    setAddressForm(EMPTY_ADDRESS);
                  }}
                >
                  Annuler
                </button>
              )}
            </form>
          </section>
        </>
      )}
    </main>
  );
}