import { useSyncExternalStore } from "react";

/**
 * Items the user deleted but can still bring back with «Отменить». They are hidden everywhere at
 * once (list and card), and the DELETE request goes out only when the undo toast expires.
 */
let hidden = new Set<string>();
const listeners = new Set<() => void>();
const publish = () => listeners.forEach((listener) => listener());

export const pendingDeletes = {
  hide(ids: string[]) { hidden = new Set([...hidden, ...ids]); publish(); },
  show(ids: string[]) { hidden = new Set([...hidden].filter((id) => !ids.includes(id))); publish(); },
};

export function useHiddenIds() {
  return useSyncExternalStore((listener) => { listeners.add(listener); return () => { listeners.delete(listener); }; }, () => hidden);
}
