import { useEffect, useRef, useState, type CSSProperties, type KeyboardEvent, type MouseEvent, type ReactNode } from "react";
import { useNavigate } from "react-router-dom";

export type MenuItem = { label: string; onSelect: () => void; danger?: boolean; disabled?: boolean } | "divider";

/** A "⋮" button with a small dropdown. Rare and destructive actions live here instead of on the page. */
export function ActionMenu({ items, label = "Действия" }: { items: MenuItem[]; label?: string }) {
  const [open, setOpen] = useState(false); const [position, setPosition] = useState<CSSProperties>({}); const root = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!open) return;
    const close = (event: Event) => { if (!root.current?.contains(event.target as Node)) setOpen(false); };
    const escape = (event: globalThis.KeyboardEvent) => { if (event.key === "Escape") setOpen(false); };
    const dismiss = () => setOpen(false);
    document.addEventListener("mousedown", close); document.addEventListener("keydown", escape); window.addEventListener("scroll", dismiss, true); window.addEventListener("resize", dismiss);
    return () => { document.removeEventListener("mousedown", close); document.removeEventListener("keydown", escape); window.removeEventListener("scroll", dismiss, true); window.removeEventListener("resize", dismiss); };
  }, [open]);
  // Fixed positioning keeps the popover above table and panel edges that clip overflow.
  const toggle = () => {
    const rect = root.current?.getBoundingClientRect();
    if (rect) { const below = window.innerHeight - rect.bottom > 220; setPosition({ position: "fixed", right: Math.max(8, window.innerWidth - rect.right), ...(below ? { top: rect.bottom + 4 } : { bottom: window.innerHeight - rect.top + 4 }) }); }
    setOpen((value) => !value);
  };
  const visible = items.filter((item, index) => item !== "divider" || (index > 0 && index < items.length - 1 && items[index - 1] !== "divider"));
  if (!visible.length) return null;
  const stop = (event: MouseEvent | KeyboardEvent) => event.stopPropagation();
  return <div className="action-menu" ref={root} onClick={stop} onKeyDown={stop}>
    <button type="button" className="menu-trigger" aria-label={label} aria-haspopup="menu" aria-expanded={open} onClick={toggle}>⋮</button>
    {open && <div className="menu-popover" role="menu" style={position}>{visible.map((item, index) => item === "divider" ? <hr key={`d${index}`} /> : <button type="button" role="menuitem" key={item.label} disabled={item.disabled} className={item.danger ? "danger" : ""} onClick={() => { setOpen(false); item.onSelect(); }}>{item.label}</button>)}</div>}
  </div>;
}

export function Dialog({ title, children, onClose, className }: { title: string; children: ReactNode; onClose: () => void; className?: string }) {
  useEffect(() => { const escape = (event: globalThis.KeyboardEvent) => { if (event.key === "Escape") onClose(); }; document.addEventListener("keydown", escape); return () => document.removeEventListener("keydown", escape); }, [onClose]);
  return <div className="modal-backdrop" role="presentation" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose(); }}><section className={`modal ${className ?? ""}`} role="dialog" aria-modal="true" aria-label={title}><button className="modal-close" onClick={onClose} aria-label="Закрыть">×</button><h2>{title}</h2>{children}</section></div>;
}

/** Short yes/no question for a destructive action. */
export function ConfirmDialog({ title, text, confirmLabel = "Удалить", pending, onConfirm, onClose }: { title: string; text?: string; confirmLabel?: string; pending?: boolean; onConfirm: () => void; onClose: () => void }) {
  return <Dialog title={title} onClose={onClose} className="modal-confirm">{text && <p className="muted">{text}</p>}<div className="dialog-actions end"><button type="button" className="secondary-button" onClick={onClose}>Отмена</button><button type="button" autoFocus className="danger-button" disabled={pending} onClick={onConfirm}>{pending ? "Удаляем…" : confirmLabel}</button></div></Dialog>;
}

/** Makes a whole table row open its card: click anywhere, or Enter from the keyboard. */
export function useRowLink() {
  const navigate = useNavigate();
  return (to: string) => ({
    className: "clickable-row", tabIndex: 0, role: "link",
    onClick: (event: MouseEvent) => { if ((event.target as HTMLElement).closest("a,button,input,label")) return; if (event.metaKey || event.ctrlKey) window.open(to, "_blank"); else navigate(to); },
    onKeyDown: (event: KeyboardEvent) => { if (event.key === "Enter" && event.target === event.currentTarget) navigate(to); },
  });
}
