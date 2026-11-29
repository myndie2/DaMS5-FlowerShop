import { useEffect, useId, useState, type FormEvent, type ReactNode } from "react";
import { ApiError } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";
import { useAuth } from "../../authentication/useAuth";
import type { FilterErrors, FilterName, FilterValues } from "../filters/kpi-filters";

interface Field {
  name: FilterName;
  label?: FilterName | "historyFrom";
  type: "date" | "datetime-local" | "number" | "text";
  value?: string;
  onChange?: (value: string) => void;
}

type Result<T> = {
  filters: FilterValues;
  outcome: { data: T } | { error: unknown };
};

export function KpiSection<T>({
  id, title, fields, defaults, validate, load, children, description, waitForSubmit = false,
}: {
  id?: string;
  title: string;
  fields: Field[];
  defaults: FilterValues;
  validate: (filters: FilterValues) => FilterErrors;
  load: (filters: FilterValues, signal: AbortSignal) => Promise<T>;
  children: (data: T, filters: FilterValues) => ReactNode;
  description?: string;
  waitForSubmit?: boolean;
}) {
  const { t, i18n } = useTranslation();
  const { login } = useAuth();
  const heading = useId();
  const [filters, setFilters] = useState<FilterValues | null>(() => waitForSubmit ? null : defaults);
  const [errors, setErrors] = useState<FilterErrors>({});
  const [result, setResult] = useState<Result<T>>();

  useEffect(() => {
    if (!filters) return;
    const controller = new AbortController();
    void load(filters, controller.signal).then(
      (data) => {
        if (!controller.signal.aborted) setResult({ filters, outcome: { data } });
      },
      (error: unknown) => {
        if (!controller.signal.aborted) setResult({ filters, outcome: { error } });
      },
    );
    return () => controller.abort();
  }, [filters, load]);

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const next = Object.fromEntries(
      [...new FormData(event.currentTarget)].map(([name, value]) => [name, String(value).trim()]),
    );
    const invalid = validate(next);
    setErrors(invalid);
    if (Object.keys(invalid).length === 0) setFilters(next);
  }

  const outcome = filters === result?.filters ? result.outcome : undefined;
  const status = outcome && "error" in outcome && outcome.error instanceof ApiError
    ? outcome.error.status : undefined;
  const errorKey = status === 401 ? "unauthorized" : status === 403 ? "forbidden"
    : status === 400 ? "badRequest" : status === 404 ? "endpointMissing" : "requestFailed";

  return (
    <section id={id} className="indicators-panel" aria-labelledby={heading}>
      <h2 id={heading}>{title}</h2>
      {description && <p>{description}</p>}
      <form onSubmit={submit} noValidate aria-label={title}>
        <fieldset>
          {fields.map(({ name, label = name, type, value, onChange }) => {
            const error = errors[name];
            const inputId = `${heading}-${name}`;
            const errorId = `${inputId}-error`;
            return (
              <div className="indicators-field" key={name}>
                <label htmlFor={inputId}>{t(`indicators.${label}`)}</label>
                <input
                  id={inputId}
                  name={name}
                  type={type}
                  value={value}
                  onChange={onChange && ((event) => onChange(event.target.value))}
                  defaultValue={value === undefined ? defaults[name] : undefined}
                  min={name === "limit" ? 1 : undefined}
                  max={name === "limit" ? 100 : undefined}
                  required
                  aria-invalid={error ? true : undefined}
                  aria-describedby={error ? errorId : undefined}
                />
                {error && <span id={errorId} role="alert">{t(`indicators.${error}`)}</span>}
              </div>
            );
          })}
        </fieldset>
        <button type="submit">{t("indicators.apply")}</button>
      </form>
      {filters && !outcome && <p role="status">{t("indicators.loading")}</p>}
      {filters && outcome && ("data" in outcome ? children(outcome.data, filters) : (
        <>
          <p role="alert">{t(`indicators.${errorKey}`)}</p>
          {status === 401 && (
            <button type="button" onClick={() => void login(i18n.language).catch(() => undefined)}>
              {t("auth.login")}
            </button>
          )}
        </>
      ))}
    </section>
  );
}
