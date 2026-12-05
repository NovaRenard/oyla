import { createContext, useContext, useMemo, useRef, useState, type PropsWithChildren } from "react";

type ToastAction = { label: string; onClick: () => void };
type Toast = { id: number; message: string; tone: "success" | "error"; action?: ToastAction };
type ToastApi = {
  show(message: string, tone?: Toast["tone"], action?: ToastAction): void;
  /**
   * «Удалено · Отменить»: [commit] runs only after the toast is gone without «Отменить».
   * Until then the caller hides the items itself and [undo] puts them back.
   */
  deferred(message: string, commit: () => void, undo: () => void, delayMs?: number): void;
};
const ToastContext = createContext<ToastApi | null>(null);

export function ToastProvider({ children }: PropsWithChildren) {
  const [toasts, setToasts] = useState<Toast[]>([]); const nextId = useRef(1);
  const value = useMemo<ToastApi>(() => {
    const remove = (id: number) => setToasts((items) => items.filter((item) => item.id !== id));
    const push = (toast: Omit<Toast, "id">, delayMs: number, onExpire?: () => void) => {
      const id = nextId.current++;
      setToasts((items) => [...items, { ...toast, id }]);
      const timer = window.setTimeout(() => { remove(id); onExpire?.(); }, delayMs);
      return { id, timer };
    };
    return {
      show(message, tone = "success", action) { push({ message, tone, action }, action ? 6000 : 4500); },
      deferred(message, commit, undo, delayMs = 6000) {
        let cancelled = false;
        const { id, timer } = push({ message, tone: "success", action: { label: "Отменить", onClick: () => { cancelled = true; window.clearTimeout(timer); remove(id); undo(); } } }, delayMs, () => { if (!cancelled) commit(); });
      },
    };
  }, []);
  return <ToastContext.Provider value={value}>{children}<div className="toast-stack" aria-live="polite">{toasts.map((toast) => <div className={`toast ${toast.tone}`} key={toast.id}><span>{toast.message}</span>{toast.action && <button type="button" className="toast-action" onClick={toast.action.onClick}>{toast.action.label}</button>}</div>)}</div></ToastContext.Provider>;
}
export const useToast = () => {
  const value = useContext(ToastContext);
  if (!value) throw new Error("useToast должен использоваться внутри ToastProvider");
  return value;
};
