import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError } from "@flowershop/api-client";

export type Read<T> = { status: "loading"; data?: T } | { status: "error"; error: unknown; data?: T } | { status: "success"; data: T };
export function useProductsRead<T>(load: (signal: AbortSignal) => Promise<T>) {
  const [result, setResult] = useState<Read<T>>({ status: "loading" });
  const [revision, setRevision] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    setResult((previous) => ({ status: "loading", data: previous.data }));
    void load(controller.signal).then(
      (data) => { if (!controller.signal.aborted) setResult({ status: "success", data }); },
      (error: unknown) => { if (!controller.signal.aborted) setResult((previous) => ({ status: "error", error, data: previous.data })); },
    );
    return () => controller.abort();
  }, [load, revision]);
  return { result, reload: useCallback(() => setRevision((value) => value + 1), []) };
}

export function productError(error: unknown) {
  if (!(error instanceof ApiError)) return "products.network" as const;
  switch (error.code) {
    case "SKU_ALREADY_USED": return "products.skuAlreadyUsed" as const;
    case "ATTRIBUTE_IN_USE": return "references.attributeDependencies" as const;
    case "STOCK_RESERVATION_CAPACITY": return "products.reservationCapacity" as const;
    case "VERSION_CONFLICT": return "products.conflict" as const;
  }
  switch (error.status) {
    case 400: return "products.invalid" as const;
    case 401: return "products.unauthorized" as const;
    case 403: return "products.forbidden" as const;
    case 404: return "products.missing" as const;
    case 409: return "products.conflict" as const;
    case 429: return "products.rateLimited" as const;
    default: return "products.serverError" as const;
  }
}

/** Single user-triggered operation. Never retries an uncertain write. */
export function useProductWrite() {
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<unknown>();
  const [uncertain, setUncertain] = useState(false);
  const [saved, setSaved] = useState(false);
  const locked = useRef(false);
  const controller = useRef<AbortController | undefined>(undefined);
  const mounted = useRef(false);
  useEffect(() => { mounted.current = true; return () => { mounted.current = false; controller.current?.abort(); }; }, []);
  async function run(action: (signal: AbortSignal) => Promise<void>, verification = false) {
    if (locked.current || (uncertain && !verification)) return;
    locked.current = true;
    setPending(true); setError(undefined); setSaved(false);
    const operation = new AbortController();
    controller.current = operation;
    let timer: ReturnType<typeof setTimeout> | undefined;
    try {
      await Promise.race([action(operation.signal), new Promise<never>((_resolve, reject) => {
        timer = setTimeout(() => { operation.abort(); reject(new Error("Request timed out")); }, 30_000);
      })]);
      if (mounted.current && !operation.signal.aborted) { setUncertain(false); setSaved(!verification); }
    } catch (failure) {
      if (mounted.current) {
        setError(failure);
        if (!verification && (!(failure instanceof ApiError) || failure.status >= 500)) setUncertain(true);
      }
    } finally {
      clearTimeout(timer); locked.current = false;
      if (mounted.current) setPending(false);
    }
  }
  return { pending, error, uncertain, saved, run };
}

/** Each form holds the revision of the data the administrator reviewed. */
export function useVersionedProductWrite(initialVersion: number | undefined) {
  const operation = useProductWrite();
  const [version, setVersion] = useState(initialVersion);
  const [conflict, setConflict] = useState(false);
  function write(action: (signal: AbortSignal, version: number | undefined) => Promise<void>) {
    if (conflict) return;
    return operation.run(async (signal) => {
      try {
        await action(signal, version);
        if (!signal.aborted && version !== undefined) setVersion(version + 1);
      } catch (error) {
        if (!signal.aborted && error instanceof ApiError && error.status === 409) setConflict(true);
        throw error;
      }
    });
  }
  function observedVersion(next: number | undefined) {
    setVersion(next);
    setConflict(false);
  }
  return { ...operation, conflict, write, observedVersion };
}
