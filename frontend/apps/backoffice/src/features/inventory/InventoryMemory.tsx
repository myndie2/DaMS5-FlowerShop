import { createContext, useContext, useState, useSyncExternalStore, type ReactNode } from "react";
import type { ProductSearchItem, ProductSearchParams, VariantWithAttributes } from "@flowershop/api-client";

export type InventoryError = "writeInvalid" | "sessionExpired" | "writeForbidden" | "writeMissing" | "conflict" | "rateLimited"
  | "uncertain" | "timeout" | "invalidStock" | "invalidPrice" | "unsafeVersion" | "variantUnverified";
type EditionData = {
  draft: string;
  snapshot?: { value: number; version: number };
  error?: InventoryError;
  reviewed: boolean;
  variant: VariantWithAttributes;
  kind: "stock" | "price";
};
export type InventoryEdition = EditionData & (
  | { phase: "editing" }
  | { phase: "pending"; operation: "read" | "write" }
  | { phase: "recovery"; reason: "session" | "uncertain" | "conflict" | "verification" }
);
type Workspace = { params: ProductSearchParams; selected?: ProductSearchItem };
type Snapshot = { editions: ReadonlyMap<string, InventoryEdition>; workspace: Workspace; writable: boolean };

export function editionKey(variantId: string, kind: "stock" | "price") { return `${variantId}/${kind}`; }

export function createInventoryMemory(writable = true) {
  let snapshot: Snapshot = { editions: new Map(), workspace: { params: { sort: "NAME_ASC", page: 0, size: 20 } }, writable };
  const listeners = new Set<() => void>();
  function publish(next: Snapshot) { snapshot = next; listeners.forEach((listener) => listener()); }
  return {
    getSnapshot: () => snapshot,
    subscribe: (listener: () => void) => { listeners.add(listener); return () => listeners.delete(listener); },
    setWritable(value: boolean) {
      if (snapshot.writable === value) return;
      const editions = new Map(snapshot.editions);
      if (!value) {
        for (const [key, entry] of editions) {
          editions.set(key, { ...entry, phase: "recovery", reviewed: false,
            reason: entry.phase === "pending" && entry.operation === "write" ? "uncertain"
              : entry.phase === "recovery" ? entry.reason : "session",
            error: entry.phase === "pending" && entry.operation === "write" ? "uncertain" : "sessionExpired" });
        }
      }
      publish({ ...snapshot, writable: value, editions });
    },
    change(key: string, change: (previous: InventoryEdition | undefined) => InventoryEdition | undefined) {
      const previous = snapshot.editions.get(key);
      const next = change(previous);
      if (next === previous) return;
      const editions = new Map(snapshot.editions);
      if (next) editions.set(key, next); else editions.delete(key);
      publish({ ...snapshot, editions });
    },
    interrupt(key: string) {
      this.change(key, (entry) => entry?.phase === "pending"
        ? { ...entry, phase: "recovery", reason: entry.operation === "write" ? "uncertain" : "session", reviewed: false,
          error: entry.operation === "write" ? "uncertain" : "sessionExpired" } : entry);
    },
    setWorkspace(change: (previous: Workspace) => Workspace) {
      publish({ ...snapshot, workspace: change(snapshot.workspace) });
    },
    abandonAll() { publish({ ...snapshot, editions: new Map(), workspace: { params: snapshot.workspace.params } }); },
  };
}
export type InventoryMemory = ReturnType<typeof createInventoryMemory>;
export const InventoryMemoryContext = createContext<InventoryMemory | null>(null);

// A boundary is also provided for isolated component consumers; the application uses the provider above RequireAuth.
export function InventoryMemoryBoundary({ children }: { children: ReactNode }) {
  const parent = useContext(InventoryMemoryContext);
  const [local] = useState(() => createInventoryMemory());
  return <InventoryMemoryContext.Provider value={parent ?? local}>{children}</InventoryMemoryContext.Provider>;
}
export function useInventoryMemory() {
  const memory = useContext(InventoryMemoryContext);
  if (!memory) throw new Error("Inventory memory provider is required");
  return memory;
}
export function useInventorySnapshot() {
  const memory = useInventoryMemory();
  return useSyncExternalStore(memory.subscribe, memory.getSnapshot, memory.getSnapshot);
}
