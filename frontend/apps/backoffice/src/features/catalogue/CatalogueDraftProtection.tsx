import { createContext, useCallback, useContext, useEffect, useId, useLayoutEffect, useRef, useState, type ReactNode } from "react";
import { useBeforeUnload } from "react-router-dom";
import { useNavigationProtection } from "../navigation/NavigationProtection";
import { useTranslation } from "@flowershop/i18n";

type RegisterDraft = (id: string, dirty: boolean) => void;
const DraftContext = createContext<RegisterDraft | undefined>(undefined);

export function useCatalogueDraft(dirty: boolean) {
  const id = useId();
  const register = useContext(DraftContext);
  useLayoutEffect(() => {
    if (!dirty || !register) return;
    register(id, true);
    return () => register(id, false);
  }, [dirty, id, register]);
}

export function CatalogueDraftProvider({ children }: { children: ReactNode }) {
  const [drafts, setDrafts] = useState<ReadonlySet<string>>(() => new Set());
  const register = useCallback((id: string, dirty: boolean) => setDrafts((previous) => {
    const next = new Set(previous);
    if (dirty) next.add(id); else next.delete(id);
    return next;
  }), []);
  const { blocker, active } = useNavigationProtection("catalogue", drafts.size > 0);
  const proceeding = useRef(false);
  const proceed = useCallback(() => {
    if (blocker.state !== "blocked" || proceeding.current) return;
    proceeding.current = true;
    blocker.proceed();
  }, [blocker]);
  useEffect(() => {
    if (blocker.state === "unblocked") proceeding.current = false;
    else if (active && blocker.state === "blocked" && drafts.size === 0) proceed();
  }, [active, blocker.state, drafts.size, proceed]);
  useBeforeUnload(useCallback((event: BeforeUnloadEvent) => {
    if (drafts.size === 0) return;
    event.preventDefault();
    event.returnValue = "";
  }, [drafts.size]));
  return <DraftContext.Provider value={register}>
    {children}
    {active && blocker.state === "blocked" && <CatalogueAbandonDialog stay={() => blocker.reset()} abandon={() => setDrafts(new Set())} />}
  </DraftContext.Provider>;
}

export function CatalogueAbandonDialog({ stay, abandon }: { stay: () => void; abandon: () => void }) {
  const { t } = useTranslation();
  const id = useId();
  const first = useRef<HTMLButtonElement>(null);
  const last = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    const previous = document.activeElement;
    first.current?.focus();
    return () => { if (previous instanceof HTMLElement && previous.isConnected) previous.focus(); };
  }, []);
  return <div className="catalogue-exit-overlay"><section className="catalogue-exit-dialog" role="alertdialog" aria-modal="true"
    aria-labelledby={`${id}-title`} aria-describedby={`${id}-description`} onKeyDown={(event) => {
      if (event.key === "Escape") { event.preventDefault(); stay(); }
      if (event.key === "Tab") {
        if (event.shiftKey && document.activeElement === first.current) { event.preventDefault(); last.current?.focus(); }
        else if (!event.shiftKey && document.activeElement === last.current) { event.preventDefault(); first.current?.focus(); }
      }
    }}>
    <h2 id={`${id}-title`}>{t("products.leaveTitle")}</h2>
    <p id={`${id}-description`}>{t("products.leaveWarning")}</p>
    <button ref={first} type="button" onClick={stay}>{t("products.leaveStay")}</button>
    <button ref={last} type="button" onClick={abandon}>{t("products.leaveAbandon")}</button>
  </section></div>;
}
