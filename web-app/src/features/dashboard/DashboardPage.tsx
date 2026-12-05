import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { api, messageForError } from "../../api/client";
import type { Child, Device, Lesson } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { isStaleDevice } from "../layout/AppLayout";

const DAY = 24 * 60 * 60 * 1000;
const isLive = (lesson: Lesson) => lesson.status === "READY" || lesson.status === "WAITING_FOR_CHILD";
const sameDay = (iso: string, day: Date) => { const d = new Date(iso); return d.getFullYear() === day.getFullYear() && d.getMonth() === day.getMonth() && d.getDate() === day.getDate(); };
const time = (iso: string) => new Intl.DateTimeFormat("ru-RU", { hour: "2-digit", minute: "2-digit" }).format(new Date(iso));
const minutesSince = (iso: string) => Math.max(0, Math.round((Date.now() - Date.parse(iso)) / 60_000));
function plural(n: number, one: string, few: string, many: string) { const a = n % 10, b = n % 100; return a === 1 && b !== 11 ? one : a >= 2 && a <= 4 && (b < 12 || b > 14) ? few : many; }
function greeting() { const h = new Date().getHours(); return h < 5 ? "Доброй ночи" : h < 12 ? "Доброе утро" : h < 18 ? "Добрый день" : "Добрый вечер"; }
/** "1.10.2" < "1.8.0" must be false, so versions are compared part by part. */
function olderVersion(a: string, b: string) { const x = a.split(".").map(Number), y = b.split(".").map(Number); for (let i = 0; i < Math.max(x.length, y.length); i++) { const d = (x[i] || 0) - (y[i] || 0); if (d) return d < 0; } return false; }

type Attention = { title: string; text: string; to: string; tone: "warn" | "info" };
function attentionItems(devices: Device[], children: Child[], lessons: Lesson[]): Attention[] {
  const items: Attention[] = [];
  devices.filter(isStaleDevice).forEach((device) => items.push({ title: "Планшет без связи", text: `${device.name}, ${Math.floor((Date.now() - Date.parse(device.lastSeenAt!)) / DAY)} дн. Проверьте питание и приложение.`, to: `/devices/${device.id}`, tone: "warn" }));
  const active = devices.filter((device) => device.status === "ACTIVE" && device.appVersion);
  const newest = active.map((device) => device.appVersion!).reduce<string | null>((best, v) => !best || olderVersion(best, v) ? v : best, null);
  const outdated = newest ? active.filter((device) => olderVersion(device.appVersion!, newest)) : [];
  if (outdated.length) items.push({ title: "Устарело приложение", text: `На ${outdated.length} ${plural(outdated.length, "планшете", "планшетах", "планшетах")} версия ниже ${newest}.`, to: "/devices", tone: "warn" });
  const lastByChild = new Map<string, number>();
  lessons.forEach((lesson) => lastByChild.set(lesson.childId, Math.max(lastByChild.get(lesson.childId) ?? 0, Date.parse(lesson.startedAt))));
  const idle = children.filter((child) => Date.now() - (lastByChild.get(child.id) ?? 0) > 14 * DAY);
  if (idle.length) items.push({ title: idle.length === 1 ? "Ребёнок без занятий 2 недели" : `${idle.length} ${plural(idle.length, "ребёнок", "ребёнка", "детей")} без занятий 2 недели`, text: idle.slice(0, 3).map((child) => [child.firstName, child.lastName].filter(Boolean).join(" ")).join(", ") + (idle.length > 3 ? " и другие" : ""), to: idle.length === 1 ? `/children/${idle[0].id}` : "/children", tone: "info" });
  return items;
}

export function DashboardPage() {
  const { user } = useAuth();
  const lessons = useQuery({ queryKey: ["lessons"], queryFn: () => api.listLessons(), refetchInterval: 30_000 });
  const devices = useQuery({ queryKey: ["devices"], queryFn: () => api.listDevices(), refetchInterval: 30_000 });
  const children = useQuery({ queryKey: ["children", "ACTIVE", ""], queryFn: () => api.listChildren({ status: "ACTIVE" }) });
  if (lessons.isLoading || devices.isLoading || children.isLoading) return <PageLoading />;
  const failed = [lessons, devices, children].find((query) => query.isError);
  if (failed) return <Failure message={messageForError(failed.error)} onRetry={() => { void lessons.refetch(); void devices.refetch(); void children.refetch(); }} />;
  const allLessons = lessons.data ?? []; const allDevices = devices.data ?? []; const activeChildren = children.data ?? [];
  const now = new Date();
  const today = allLessons.filter((lesson) => sameDay(lesson.startedAt, now)).sort((a, b) => a.startedAt.localeCompare(b.startedAt));
  const live = allLessons.filter(isLive).sort((a, b) => b.startedAt.localeCompare(a.startedAt));
  const inLastDays = (from: number, to: number) => allLessons.filter((lesson) => { const age = Date.now() - Date.parse(lesson.startedAt); return age >= from * DAY && age < to * DAY && lesson.status !== "CANCELLED" && lesson.status !== "EXPIRED"; }).length;
  const week = inLastDays(0, 7); const previousWeek = inLastDays(7, 14);
  const newChildren = activeChildren.filter((child) => Date.now() - Date.parse(child.createdAt) < 30 * DAY).length;
  const connected = allDevices.filter((device) => device.status === "ACTIVE"); const online = connected.filter((device) => device.isOnline).length; const stale = connected.filter(isStaleDevice).length;
  const finished = allLessons.filter((lesson) => lesson.status === "COMPLETED" && lesson.durationMs && Date.now() - Date.parse(lesson.startedAt) < 30 * DAY);
  const avgMinutes = finished.length ? Math.round(finished.reduce((sum, lesson) => sum + lesson.durationMs!, 0) / finished.length / 60_000) : null;
  const attention = attentionItems(allDevices, activeChildren, allLessons);
  const dateText = new Intl.DateTimeFormat("ru-RU", { weekday: "long", day: "numeric", month: "long" }).format(now);
  return <>
    <div className="page-heading"><div><h1>{greeting()}{user?.firstName ? `, ${user.firstName}` : ""}</h1><p className="muted">{dateText[0].toUpperCase() + dateText.slice(1)} · {today.length ? `сегодня ${today.length} ${plural(today.length, "занятие", "занятия", "занятий")}` : "сегодня занятий ещё не было"}</p></div>
      <Link className="primary-button" to="/children?new=1">Добавить ребёнка</Link></div>
    {live.slice(0, 1).map((lesson) => <section className="live-banner" key={lesson.id}><span className="live-dot" /><div><small>Идёт сейчас{live.length > 1 ? ` · ещё ${live.length - 1}` : ""}</small><strong>{lesson.childName} · {lesson.templateName ?? "Занятие"}</strong><span>{lesson.specialistName} · {lesson.exerciseCount} {plural(lesson.exerciseCount, "задание", "задания", "заданий")} · {minutesSince(lesson.startedAt)} мин</span></div><Link to={`/lessons/${lesson.id}`}>Открыть</Link></section>)}
    <div className="kpi-grid">
      <Link className="kpi" to="/children"><span>Активных детей</span><strong>{activeChildren.length}</strong><small className={newChildren ? "good" : ""}>{newChildren ? `+${newChildren} за месяц` : "без новых за месяц"}</small></Link>
      <Link className="kpi" to="/lessons"><span>Занятий за неделю</span><strong>{week}</strong><small className={week >= previousWeek && week ? "good" : ""}>{week - previousWeek === 0 ? "как на прошлой неделе" : `${week - previousWeek > 0 ? "+" : ""}${week - previousWeek} к прошлой`}</small></Link>
      <Link className="kpi" to="/devices"><span>Планшеты онлайн</span><strong>{online} из {connected.length}</strong><small className={stale ? "warn" : ""}>{stale ? `${stale} без связи больше 3 дней` : !connected.length ? "планшеты не подключены" : online === connected.length ? "все на связи" : "остальные были на связи недавно"}</small></Link>
      <Link className="kpi" to="/lessons"><span>Среднее занятие</span><strong>{avgMinutes !== null ? `${avgMinutes} мин` : "—"}</strong><small>{finished.length ? `по ${finished.length} ${plural(finished.length, "занятию", "занятиям", "занятиям")} за 30 дней` : "завершённых занятий пока нет"}</small></Link>
    </div>
    <div className="overview-columns">
      <section className="list-card"><header><h2>Сегодня</h2><Link to="/lessons">Все занятия</Link></header>
        {today.length ? today.map((lesson) => <Link className="list-row" to={`/lessons/${lesson.id}`} key={lesson.id}><time style={{ color: isLive(lesson) ? "#1f4d3b" : lesson.status === "COMPLETED" ? "#5f6b64" : undefined }}>{time(lesson.startedAt)}</time><div><strong>{lesson.childName}</strong><span>{lesson.specialistName} · {lesson.templateName ?? "Занятие"}</span></div><LessonPill lesson={lesson} /></Link>)
          : <p className="list-empty">Сегодня занятий ещё не было. Занятие начинается на планшете специалиста.</p>}
      </section>
      <section className="list-card narrow-card"><header><h2>Требует внимания</h2></header>
        {attention.length ? attention.map((item) => <Link className="list-row" to={item.to} key={item.title + item.text}><span className="dot" style={{ background: item.tone === "warn" ? "#d98a0b" : "#6a8fbf" }} /><div><strong>{item.title}</strong><span>{item.text}</span></div></Link>)
          : <p className="list-empty">Всё в порядке: планшеты на связи, все дети занимаются.</p>}
      </section>
    </div>
  </>;
}

function LessonPill({ lesson }: { lesson: Lesson }) {
  if (isLive(lesson)) return <span className="pill live">Идёт</span>;
  if (lesson.status === "COMPLETED") return <span className="pill done">Завершено</span>;
  return <span className="pill muted">{lesson.status === "CANCELLED" ? "Отменено" : "Истекло"}</span>;
}

export function EmptyDevices() { return <div className="empty-state"><strong>Планшеты ещё не подключены</strong><p>Создайте код подключения в разделе «Планшеты», чтобы добавить первый планшет.</p><Link className="primary-button" to="/devices">Открыть планшеты</Link></div>; }
export function PageLoading() { return <div className="panel centered">Загружаем данные…</div>; }
export function Failure({ message, onRetry }: { message: string; onRetry: () => void }) { return <div className="panel centered"><strong>Не удалось загрузить данные</strong><p>{message}</p><button className="secondary-button" onClick={onRetry}>Попробовать снова</button></div>; }
