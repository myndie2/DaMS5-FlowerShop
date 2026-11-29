import { useCallback, useEffect, useId, useLayoutEffect, useRef, useState, useSyncExternalStore, type ReactNode } from "react";
import { useBeforeUnload } from "react-router-dom";
import { NavigationProtectionProvider, useNavigationProtection, useNavigationProtectionContext } from "../navigation/NavigationProtection";
import { useTranslation } from "@flowershop/i18n";
import { createInventoryMemory, InventoryMemoryContext } from "./InventoryMemory";

// Only catalogue work data is retained in memory. No credentials or browser storage.
export function InventoryProtectionProvider(props: { children: ReactNode; authorized?: boolean }) {
  const context = useNavigationProtectionContext();
  if (!context) return <NavigationProtectionProvider><InventoryProtectionContent {...props} /></NavigationProtectionProvider>;
  return <InventoryProtectionContent {...props} />;
}

function InventoryProtectionContent({ children, authorized = true }: { children: ReactNode; authorized?: boolean }) {
  const [memory] = useState(() => createInventoryMemory(authorized));
  const snapshot = useSyncExternalStore(memory.subscribe, memory.getSnapshot, memory.getSnapshot);
  useLayoutEffect(() => memory.setWritable(authorized), [memory, authorized]);
  const { blocker, active } = useNavigationProtection("inventory", snapshot.editions.size > 0);
  const proceeding = useRef(false);
  const proceed = useCallback(() => {
    if (blocker.state !== "blocked" || proceeding.current) return;
    proceeding.current = true;
    blocker.proceed();
  }, [blocker]);
  useEffect(() => {
    if (blocker.state === "unblocked") proceeding.current = false;
    else if (active && blocker.state === "blocked" && snapshot.editions.size === 0) proceed();
  }, [active, blocker.state, snapshot.editions.size, proceed]);
  useBeforeUnload(useCallback((event: BeforeUnloadEvent) => {
    if (snapshot.editions.size === 0) return;
    event.preventDefault();
    event.returnValue = "";
  }, [snapshot.editions.size]));
  return <InventoryMemoryContext.Provider value={memory}>
    {children}
    {active && blocker.state === "blocked" && snapshot.editions.size > 0 && <InventoryAbandonDialog stay={() => blocker.reset()} abandon={() => {
      memory.abandonAll();
      proceed();
    }} />}
  </InventoryMemoryContext.Provider>;
}

export function InventoryAbandonDialog({ stay, abandon }: { stay: () => void; abandon: () => void }) {
  const { t } = useTranslation();
  const id = useId();
  const first = useRef<HTMLButtonElement>(null);
  const last = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    const previous = document.activeElement;
    first.current?.focus();
    return () => { if (previous instanceof HTMLElement && previous.isConnected) previous.focus(); };
  }, []);
  return <div className="inventory-exit-overlay"><section className="inventory-exit-dialog" role="alertdialog" aria-modal="true"
    aria-labelledby={`${id}-title`} aria-describedby={`${id}-description`} onKeyDown={(event) => {
      if (event.key === "Escape") { event.preventDefault(); stay(); }
      if (event.key === "Tab") {
        if (event.shiftKey && document.activeElement === first.current) { event.preventDefault(); last.current?.focus(); }
        else if (!event.shiftKey && document.activeElement === last.current) { event.preventDefault(); first.current?.focus(); }
      }
    }}>
    <h2 id={`${id}-title`}>{t("inventory.exitTitle")}</h2>
    <p id={`${id}-description`}>{t("inventory.exitWarning")}</p>
    <button ref={first} type="button" onClick={stay}>{t("inventory.exitStay")}</button>
    <button ref={last} type="button" onClick={abandon}>{t("inventory.exitAbandon")}</button>
  </section></div>;
}
