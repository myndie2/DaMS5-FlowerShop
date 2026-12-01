import { useEffect, useLayoutEffect, useRef, useState, type FormEvent } from "react";
import { createPortal } from "react-dom";
import { InventoryAbandonDialog } from "./InventoryProtection";
import { editionKey, useInventoryMemory, useInventorySnapshot, type InventoryError } from "./InventoryMemory";
import { ApiError, type VariantWithAttributes } from "@flowershop/api-client";
import { useTranslation } from "@flowershop/i18n";

// Reject malformed input before converting it; no monetary arithmetic or rounding.
function readValue(text: string, kind: "stock" | "price") {
  const input = text.trim();
  if (kind === "stock") {
    if (!/^\d+$/.test(input)) return undefined;
    const value = Number(input);
    return Number.isSafeInteger(value) && value <= 2147483647 ? value : undefined;
  }
  if (!/^\d+(?:[.,]\d{1,2})?$/.test(input)) return undefined;
  const [whole] = input.split(/[.,]/);
  if (whole!.replace(/^0+(?=\d)/, "").length > 10) return undefined;
  return Number(input.replace(",", "."));
}

function errorKey(error: unknown): InventoryError {
  if (error instanceof ApiError) {
    switch (error.status) {
      case 400: return "writeInvalid";
      case 401: return "sessionExpired";
      case 403: return "writeForbidden";
      case 404: return "writeMissing";
      case 409: return "conflict";
      case 429: return "rateLimited";
      default: return "uncertain";
    }
  }
  return error instanceof DOMException && error.name === "TimeoutError" ? "timeout" : "uncertain";
}

type Props<T> = {
  kind: "stock" | "price";
  variant: VariantWithAttributes;
  onEditingChange: (delta: number) => void;
  sku: string;
  availability: "available" | "missing" | "unverified";
  verificationContext: object;
  editorTarget: HTMLElement | null;
  current?: T;
  valueOf: (data: T) => number;
  write: (value: number, expectedVersion: number | undefined, signal: AbortSignal) => Promise<T>;
  read: (signal: AbortSignal) => Promise<T>;
  onChange: (data: T) => void;
};

export function InventoryEditor<T extends { version: number }>({ kind, variant, sku, current, valueOf, write, read, onChange, onEditingChange, availability, verificationContext, editorTarget }: Props<T>) {
  const { t } = useTranslation();
  const memory = useInventoryMemory();
  const state = useInventorySnapshot();
  const key = editionKey(variant.variantId, kind);
  const entry = state.editions.get(key);
  const editing = entry !== undefined;
  const busy = entry?.phase === "pending";
  const requiresReload = entry?.phase === "recovery";
  const [success, setSuccess] = useState(false);
  const [exitIntent, setExitIntent] = useState<"none" | "confirm">("none");
  const [verifiedContext, setVerifiedContext] = useState<object>();
  const trigger = useRef<HTMLButtonElement>(null);
  const form = useRef<HTMLFormElement>(null);
  const restoreFocus = useRef(false);
  const currentVerification = useRef(verificationContext);
  useLayoutEffect(() => { currentVerification.current = verificationContext; }, [verificationContext]);
  useLayoutEffect(() => {
    if (!editing && restoreFocus.current) {
      restoreFocus.current = false;
      trigger.current?.focus();
    }
  }, [editing]);
  const available = availability === "available" || verifiedContext === verificationContext;
  const locked = useRef(false);
  const mounted = useRef(false);
  const operation = useRef<AbortController | undefined>(undefined);
  const deadline = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      operation.current?.abort();
      clearTimeout(deadline.current);
      memory.interrupt(key);
    };
  }, [memory, key]);
  useEffect(() => {
    if (!editing) return;
    onEditingChange(1);
    return () => onEditingChange(-1);
  }, [editing, onEditingChange]);

  async function execute(reload: boolean) {
    const latest = memory.getSnapshot();
    const captured = latest.editions.get(key);
    if (!latest.writable || !captured || captured.phase === "pending" || locked.current) return;
    const value = readValue(captured.draft, kind);
    if (!reload && value === undefined) {
      memory.change(key, (previous) => previous && { ...previous, error: kind === "stock" ? "invalidStock" : "invalidPrice" });
      return;
    }
    if (!reload && (!available || captured.phase === "recovery")) return;
    if (!reload && captured.snapshot && (!Number.isSafeInteger(captured.snapshot.version) || captured.snapshot.version < 0)) {
      memory.change(key, (previous) => previous && { ...previous, phase: "recovery", reason: "verification", error: "unsafeVersion" });
      return;
    }
    locked.current = true;
    memory.change(key, (previous) => previous && { ...previous, phase: "pending", operation: reload ? "read" : "write", error: undefined });
    const controller = new AbortController();
    operation.current = controller;
    try {
      const timeout = new Promise<never>((_resolve, reject) => {
        deadline.current = setTimeout(() => {
          const failure = new DOMException("Request timed out", "TimeoutError");
          controller.abort(failure);
          reject(failure);
        }, 30_000);
      });
      const result = await Promise.race([reload ? read(controller.signal) : write(value!, captured.snapshot?.version, controller.signal), timeout]);
      if (!mounted.current || controller.signal.aborted || !memory.getSnapshot().writable) return;
      if (reload) {
        const safeVersion = Number.isSafeInteger(result.version) && result.version >= 0;
        memory.change(key, (previous) => previous && { ...previous, snapshot: { value: valueOf(result), version: result.version }, reviewed: true,
          ...(safeVersion ? { phase: "editing", error: undefined } : { phase: "recovery", reason: "verification", error: "unsafeVersion" }) });
        setVerifiedContext(currentVerification.current);
        onChange(result);
      } else {
        onChange(result);
        close();
        setSuccess(true);
      }
    } catch (failure) {
      if (!mounted.current || !memory.getSnapshot().writable) return;
      const error = errorKey(controller.signal.aborted ? controller.signal.reason : failure);
      const recover = reload || !(failure instanceof ApiError) || failure.status === 409 || failure.status >= 500;
      memory.change(key, (previous) => previous && { ...previous, error,
        ...(recover ? { phase: "recovery", reason: failure instanceof ApiError && failure.status === 409 ? "conflict" : "uncertain" } : { phase: "editing" }) });
    } finally {
      clearTimeout(deadline.current);
      locked.current = false;
    }
  }

  function open() {
    if (!memory.getSnapshot().writable) return;
    memory.change(key, () => ({ kind, variant, phase: "editing", reviewed: false, draft: current ? String(valueOf(current)) : "",
      snapshot: current ? { value: valueOf(current), version: current.version } : undefined }));
    setVerifiedContext(undefined);
    setSuccess(false);
  }
  function close() {
    restoreFocus.current = form.current?.contains(document.activeElement) ?? false;
    memory.change(key, () => undefined);
  }
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    void execute(false);
  }
  const title = kind === "stock" ? (entry?.snapshot ? "inventory.editStock" : "inventory.initStock")
    : (entry?.snapshot ? "inventory.editPrice" : "inventory.initPrice");
  const action = kind === "stock" ? (current ? "inventory.editStock" : "inventory.initStock")
    : (current ? "inventory.editPrice" : "inventory.initPrice");
  return <>
    {!editing && <button ref={trigger} type="button" disabled={!state.writable || !available} aria-label={`${t(action)} — ${sku}`} title={t(action)} onClick={open}>{t(kind === "stock" ? "inventory.stock" : "inventory.price")}</button>}
    {editorTarget && success && createPortal(<p className="inventory-edit-success" role="status"><strong>{sku}</strong><span>{t("inventory.saved")}</span></p>, editorTarget)}
    {editorTarget && entry && createPortal(<form ref={form} className="inventory-editor" aria-label={`${t(title)} — ${sku}`} onSubmit={submit} noValidate>
      {exitIntent === "confirm" && <InventoryAbandonDialog stay={() => setExitIntent("none")} abandon={() => {
        setExitIntent("none"); close();
      }} />}
      <h3>{t(title)} — {sku}</h3>
      {entry.snapshot && <p>{t("inventory.serverValue", { value: entry.snapshot.value, version: entry.snapshot.version })}</p>}
      {entry.phase === "recovery" && <p role="status">{t("inventory.recoveryRequired")}</p>}
      <label>{t(kind === "stock" ? "inventory.quantityInput" : "inventory.amountInput")}
        <input type="text" inputMode={kind === "stock" ? "numeric" : "decimal"} value={entry.draft} disabled={busy || !state.writable}
          onChange={(event) => memory.change(key, (previous) => previous && { ...previous, draft: event.target.value })} autoFocus />
      </label>
      <p>{t(kind === "stock" ? "inventory.stockHint" : "inventory.priceHint")}</p>
      {entry.error && <p role="alert">{t(`inventory.${entry.error}`)}</p>}
      {entry.reviewed && <p role="status">{t("inventory.review")}</p>}
      {busy && <p role="status">{t("inventory.saving")}</p>}
      <div className="inventory-editor-actions">
        <button type="submit" disabled={!state.writable || busy || requiresReload || !available}>{t(entry.reviewed ? "inventory.confirmSave" : "inventory.save")}</button>
        {(requiresReload || !available) && <button type="button" disabled={busy || !state.writable} onClick={() => void execute(true)}>{t("inventory.reload")}</button>}
        <button type="button" disabled={busy} onClick={() => requiresReload ? setExitIntent("confirm") : close()}>{t("inventory.cancel")}</button>
      </div>
    </form>, editorTarget)}
  </>;
}
