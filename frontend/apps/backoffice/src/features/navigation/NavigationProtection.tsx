import { createContext, useCallback, useContext, useLayoutEffect, useState, type ReactNode } from "react";
import { useBlocker } from "react-router-dom";

type Blocker = ReturnType<typeof useBlocker>;
type NavigationProtectionContextValue = {
  blocker: Blocker;
  register: (id: string, dirty: boolean) => void;
  activeId?: string;
};
const NavigationProtectionContext = createContext<NavigationProtectionContextValue | undefined>(undefined);

export function NavigationProtectionProvider({ children }: { children: ReactNode }) {
  const [protections, setProtections] = useState<ReadonlyMap<string, boolean>>(() => new Map());
  const activeId = [...protections].find(([, dirty]) => dirty)?.[0];
  const blocker = useBlocker(activeId !== undefined);
  const register = useCallback((id: string, dirty: boolean) => setProtections((previous) => {
    const next = new Map(previous);
    if (dirty) next.set(id, true); else next.delete(id);
    return next;
  }), []);
  return <NavigationProtectionContext.Provider value={{ blocker, register, activeId }}>
    {children}
  </NavigationProtectionContext.Provider>;
}

export function useNavigationProtection(id: string, dirty: boolean) {
  const context = useContext(NavigationProtectionContext);
  if (!context) throw new Error("NavigationProtectionProvider is required.");
  const { register } = context;
  useLayoutEffect(() => {
    register(id, dirty);
    return () => register(id, false);
  }, [id, dirty, register]);
  return { blocker: context.blocker, active: context.activeId === id };
}

export function useNavigationProtectionContext() {
  return useContext(NavigationProtectionContext);
}
