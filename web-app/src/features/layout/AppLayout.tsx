import { useQuery } from "@tanstack/react-query";
import { useEffect, useState, type ReactNode } from "react";
import { NavLink, Outlet, useLocation } from "react-router-dom";
import { api } from "../../api/client";
import type { Device, Membership } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";

export const roleTitle: Record<Membership["role"], string> = { OWNER: "Владелец", ADMIN: "Администратор", METHODIST: "Методист", SPECIALIST: "Специалист" };
export const STALE_DEVICE_MS = 3 * 24 * 60 * 60 * 1000;
/** A connected tablet that has been silent for days: probably switched off or the app was removed. */
export const isStaleDevice = (device: Device) => device.status === "ACTIVE" && !device.isOnline && Boolean(device.lastSeenAt) && Date.now() - Date.parse(device.lastSeenAt!) > STALE_DEVICE_MS;
export const initials = (...parts: Array<string | undefined>) => parts.filter(Boolean).map((part) => part!.trim()[0]?.toUpperCase() ?? "").join("").slice(0, 2) || "•";

const icon = (path: ReactNode) => <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">{path}</svg>;
const icons = {
  overview: icon(<><rect x="3" y="3" width="7" height="9" rx="1.5" /><rect x="14" y="3" width="7" height="5" rx="1.5" /><rect x="14" y="12" width="7" height="9" rx="1.5" /><rect x="3" y="16" width="7" height="5" rx="1.5" /></>),
  lessons: icon(<><rect x="3" y="5" width="18" height="16" rx="2" /><path d="M3 10h18M8 3v4M16 3v4" /></>),
  children: icon(<><circle cx="12" cy="8" r="4" /><path d="M4 21c0-4 4-6 8-6s8 2 8 6" /></>),
  specialists: icon(<><circle cx="9" cy="8" r="3.5" /><path d="M2 20c0-3.5 3-5.5 7-5.5s7 2 7 5.5M16 4.5a3.5 3.5 0 0 1 0 7M18 14.5c2.5.5 4 2.3 4 5.5" /></>),
  exercises: icon(<path d="M4 5h7v7H4zM13 5h7v7h-7zM4 14h7v6H4zM13 14h7v6h-7z" />),
  templates: icon(<path d="M5 4h14v16H5zM9 8h6M9 12h6M9 16h3" />),
  devices: icon(<><rect x="5" y="2.5" width="14" height="19" rx="2.5" /><path d="M11 18h2" /></>),
  settings: icon(<><circle cx="12" cy="12" r="3" /><path d="M12 2v3M12 19v3M2 12h3M19 12h3M4.9 4.9 7 7M17 17l2.1 2.1M4.9 19.1 7 17M17 7l2.1-2.1" /></>),
  logout: icon(<path d="M15 4h4v16h-4M10 8l-4 4 4 4M6 12h10" />),
  menu: icon(<path d="M4 7h16M4 12h16M4 17h16" />),
};

type Item = { to: string; label: string; icon: ReactNode; badge?: { text: string; tone: "live" | "warn" } };

export function AppLayout() {
  const { center, user, role, signOut } = useAuth(); const location = useLocation(); const [open, setOpen] = useState(false);
  useEffect(() => setOpen(false), [location.pathname]);
  // Shared with the overview and devices pages through the query cache.
  const lessons = useQuery({ queryKey: ["lessons"], queryFn: () => api.listLessons(), refetchInterval: 30_000 });
  const devices = useQuery({ queryKey: ["devices"], queryFn: () => api.listDevices(), refetchInterval: 30_000 });
  const live = (lessons.data ?? []).filter((lesson) => lesson.status === "READY" || lesson.status === "WAITING_FOR_CHILD").length;
  const deviceProblems = (devices.data ?? []).filter(isStaleDevice).length;
  const groups: Array<[string, Item[]]> = [
    ["Работа", [{ to: "/overview", label: "Обзор", icon: icons.overview }, { to: "/lessons", label: "Занятия", icon: icons.lessons, badge: live ? { text: `${live} идёт`, tone: "live" } : undefined }]],
    ["Люди", [{ to: "/children", label: "Дети", icon: icons.children }, { to: "/specialists", label: "Специалисты", icon: icons.specialists }]],
    ["Контент", [{ to: "/content/exercises", label: "Упражнения", icon: icons.exercises }, { to: "/content/templates", label: "Шаблоны занятий", icon: icons.templates }]],
    ["Центр", [{ to: "/devices", label: "Планшеты", icon: icons.devices, badge: deviceProblems ? { text: String(deviceProblems), tone: "warn" } : undefined }, { to: "/settings", label: "Настройки", icon: icons.settings }]],
  ];
  const roleName = role ? roleTitle[role] : "";
  return <div className="app-shell">
    <aside className={`sidebar ${open ? "open" : ""}`} aria-label="Меню">
      <div className="sidebar-center"><span className="center-mark">{(center?.name ?? "o").trim()[0]?.toLowerCase()}</span><div><strong>{center?.name}</strong><span>{roleName}</span></div></div>
      <nav>{groups.map(([title, items]) => <div className="nav-group" key={title}><span className="nav-title">{title}</span>{items.map((item) => <NavLink key={item.to} to={item.to} className={({ isActive }) => isActive ? "active" : ""}>{item.icon}<span>{item.label}</span>{item.badge && <em className={`nav-badge ${item.badge.tone}`}>{item.badge.text}</em>}</NavLink>)}</div>)}</nav>
      <div className="sidebar-user"><span className="avatar small blue">{initials(user?.firstName, user?.lastName)}</span><div><strong>{[user?.firstName, user?.lastName?.[0] ? `${user.lastName[0]}.` : ""].filter(Boolean).join(" ")}</strong><span>{roleName}</span></div><button type="button" className="icon-button" aria-label="Выйти" title="Выйти" onClick={() => void signOut()}>{icons.logout}</button></div>
    </aside>
    {open && <div className="sidebar-scrim" onClick={() => setOpen(false)} />}
    <div className="content-shell">
      <header className="mobile-topbar"><button type="button" className="icon-button" aria-label="Открыть меню" onClick={() => setOpen(true)}>{icons.menu}</button><strong>{center?.name}</strong></header>
      <main className="main-content"><Outlet /></main>
    </div>
  </div>;
}
