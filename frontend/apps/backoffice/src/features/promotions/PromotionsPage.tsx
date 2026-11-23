import { useEffect, useState, type FormEvent } from "react";
import { ApiError, type Promotion, type PromotionInput, type createPromotionAdminClient } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import "./promotions.css";

type PromotionClient = ReturnType<typeof createPromotionAdminClient>;

function localDateTime(iso?: string) {
  if (!iso) return "";
  const date = new Date(iso);
  const local = new Date(date.getTime() - date.getTimezoneOffset() * 60_000);
  return local.toISOString().slice(0, 16);
}

function readPromotion(form: HTMLFormElement, existing?: Promotion): PromotionInput | undefined {
  const fields = new FormData(form);
  const code = String(fields.get("code")).trim();
  const discountType = fields.get("discountType") === "FIXED_AMOUNT" ? "FIXED_AMOUNT" : "PERCENTAGE";
  const value = Number(fields.get("value"));
  const start = String(fields.get("startDate"));
  const end = String(fields.get("endDate"));
  const startDate = start === localDateTime(existing?.startDate) && existing
    ? new Date(existing.startDate) : new Date(start);
  const endDate = end === localDateTime(existing?.endDate) && existing
    ? new Date(existing.endDate) : new Date(end);
  const productIds = [...new Set(String(fields.get("productIds")).split(/[\s,]+/).filter(Boolean))];
  const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
  if (
    !code || !Number.isFinite(value) || value < 0.01 || value > (discountType === "PERCENTAGE" ? 100 : 1_000_000)
    || !(endDate > startDate) || productIds.some((id) => !uuid.test(id))
  ) return undefined;
  return {
    code, discountType, value, startDate: startDate.toISOString(), endDate: endDate.toISOString(),
    active: fields.has("active"), productIds,
  };
}

function errorKey(error: unknown) {
  if (error instanceof ApiError) {
    if (error.status === 401 || error.status === 403) return "promotions.unauthorized";
    if (error.status === 409) return "promotions.conflict";
    if (error.status === 400) return "promotions.invalid";
  }
  return "promotions.unavailable";
}

export function PromotionsPage({ client }: { client?: PromotionClient }) {
  const { t } = useTranslation();
  return (
    <section className="promotions">
      <h1>{t("promotions.title")}</h1>
      {client ? <PromotionManagement client={client} /> : <p>{t("promotions.sessionRequired")}</p>}
    </section>
  );
}

function PromotionManagement({ client }: { client: PromotionClient }) {
  const { t, i18n } = useTranslation();
  const [promotions, setPromotions] = useState<Promotion[]>([]);
  const [loading, setLoading] = useState(true);
  const [loaded, setLoaded] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const [editing, setEditing] = useState<Promotion | "new">();
  const [deleting, setDeleting] = useState<Promotion>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ReturnType<typeof errorKey>>();
  const dateFormat = new Intl.DateTimeFormat(i18n.language, { dateStyle: "medium", timeStyle: "short" });

  useEffect(() => {
    const controller = new AbortController();
    client.list(controller.signal).then(
      (rows) => {
        if (!controller.signal.aborted) {
          setPromotions(rows);
          setLoaded(true);
          setLoading(false);
        }
      },
      (failure) => {
        if (!controller.signal.aborted) {
          setError(errorKey(failure));
          setLoading(false);
        }
      },
    );
    return () => controller.abort();
  }, [attempt, client]);

  const existing = editing === "new" ? undefined : editing;

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    const input = readPromotion(event.currentTarget, existing);
    if (!input) {
      setError("promotions.invalid");
      return;
    }
    setBusy(true);
    setError(undefined);
    try {
      const row = existing ? await client.update(existing.promotionId, input) : await client.create(input);
      setPromotions((rows) => existing
        ? rows.map((value) => value.promotionId === row.promotionId ? row : value)
        : [...rows, row]);
      setEditing(undefined);
    } catch (failure) {
      setError(errorKey(failure));
    } finally {
      setBusy(false);
    }
  }

  async function remove(promotion: Promotion) {
    if (busy) return;
    setBusy(true);
    setError(undefined);
    try {
      await client.remove(promotion.promotionId);
      setPromotions((rows) => rows.filter((row) => row.promotionId !== promotion.promotionId));
      setDeleting(undefined);
    } catch (failure) {
      setError(errorKey(failure));
    } finally {
      setBusy(false);
    }
  }

  function refresh() {
    setError(undefined);
    setLoading(true);
    setLoaded(false);
    setPromotions([]);
    setAttempt((value) => value + 1);
  }

  const locked = busy || !!editing || !!deleting;
  return (
    <>
      {loading && <p role="status">{t("promotions.loading")}</p>}
      {error && <p role="alert">{t(error)}</p>}
      {!loading && (
        <div className="promotion-actions">
          <button type="button" disabled={locked || !loaded} onClick={() => { setError(undefined); setEditing("new"); }}>
            {t("promotions.create")}
          </button>
          <button type="button" disabled={locked} onClick={refresh}>{t("promotions.refresh")}</button>
        </div>
      )}

      {editing && (
        <form className="promotion-panel" key={existing?.promotionId ?? "new"} onSubmit={(event) => void save(event)}>
          <h2>{t(existing ? "promotions.edit" : "promotions.create")}</h2>
          <fieldset disabled={busy}>
            <label>{t("promotions.code")}<input name="code" required maxLength={50} defaultValue={existing?.code} /></label>
            <label>{t("promotions.type")}
              <select name="discountType" defaultValue={existing?.discountType ?? "PERCENTAGE"}>
                <option value="PERCENTAGE">{t("promotions.percentage")}</option>
                <option value="FIXED_AMOUNT">{t("promotions.fixed")}</option>
              </select>
            </label>
            <label>{t("promotions.value")}<input name="value" type="number" min="0.01" step="0.01" required defaultValue={existing?.value} /></label>
            <label>{t("promotions.start")}<input name="startDate" type="datetime-local" required defaultValue={localDateTime(existing?.startDate)} /></label>
            <label>{t("promotions.end")}<input name="endDate" type="datetime-local" required defaultValue={localDateTime(existing?.endDate)} /></label>
            <label>{t("promotions.products")}<input name="productIds" defaultValue={existing?.productIds.join(", ")} /></label>
            <label className="promotion-checkbox"><input name="active" type="checkbox" defaultChecked={existing?.active ?? true} />{t("promotions.active")}</label>
          </fieldset>
          <div className="promotion-actions">
            <button type="submit" disabled={busy}>{t("promotions.save")}</button>
            <button type="button" disabled={busy} onClick={() => { setEditing(undefined); setError(undefined); }}>{t("promotions.cancel")}</button>
          </div>
        </form>
      )}

      {deleting && (
        <section className="promotion-panel" aria-label={t("promotions.confirmTitle")}>
          <p>{t("promotions.confirmRemove", { code: deleting.code })}</p>
          <div className="promotion-actions">
            <button type="button" disabled={busy} onClick={() => void remove(deleting)}>{t("promotions.confirmTitle")}</button>
            <button type="button" disabled={busy} onClick={() => { setDeleting(undefined); setError(undefined); }}>{t("promotions.cancel")}</button>
          </div>
        </section>
      )}

      {!loading && !error && promotions.length === 0 && <p>{t("promotions.empty")}</p>}
      {promotions.length > 0 && (
        <div className="promotion-panel promotion-table">
          <table>
            <caption>{t("promotions.title")}</caption>
            <thead><tr>
              <th scope="col">{t("promotions.code")}</th>
              <th scope="col">{t("promotions.value")}</th>
              <th scope="col">{t("promotions.start")}</th>
              <th scope="col">{t("promotions.end")}</th>
              <th scope="col">{t("promotions.status")}</th>
              <th scope="col">{t("promotions.actions")}</th>
            </tr></thead>
            <tbody>{promotions.map((row) => (
              <tr key={row.promotionId}>
                <th scope="row">{row.code}</th>
                <td>{new Intl.NumberFormat(i18n.language, row.discountType === "PERCENTAGE"
                  ? { style: "percent", maximumFractionDigits: 2 }
                  : { style: "currency", currency: "EUR" }).format(row.discountType === "PERCENTAGE" ? row.value / 100 : row.value)}</td>
                <td>{dateFormat.format(new Date(row.startDate))}</td>
                <td>{dateFormat.format(new Date(row.endDate))}</td>
                <td>{t(row.active ? "promotions.active" : "promotions.inactive")}</td>
                <td className="promotion-actions">
                  <button type="button" disabled={locked} onClick={() => { setError(undefined); setEditing(row); }}>{t("promotions.edit")}</button>
                  <button type="button" disabled={locked} onClick={() => { setError(undefined); setDeleting(row); }}>{t("promotions.remove")}</button>
                </td>
              </tr>
            ))}</tbody>
          </table>
        </div>
      )}
    </>
  );
}
