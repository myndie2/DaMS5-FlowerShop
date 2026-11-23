import { useEffect, useState } from "react";

type Resource<T> =
  | { status: "loading" }
  | { status: "success"; data: T }
  | { status: "error"; error: unknown };

/** The caller memoizes load. Aborted/obsolete reads never replace newer data. */
export function useResource<T>(load: (signal: AbortSignal) => Promise<T>) {
  const [resource, setResource] = useState<Resource<T>>({ status: "loading" });
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    setResource({ status: "loading" });
    void load(controller.signal).then(
      (data) => {
        if (!controller.signal.aborted) setResource({ status: "success", data });
      },
      (error: unknown) => {
        if (!controller.signal.aborted) setResource({ status: "error", error });
      },
    );
    return () => controller.abort();
  }, [load, attempt]);
  return { resource, retry: () => setAttempt((value) => value + 1) };
}
