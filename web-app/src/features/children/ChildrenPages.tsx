import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useMemo, useState } from "react";
import { Link, Navigate, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { api, messageForError } from "../../api/client";
import type { CatalogStatus, Child, Lesson } from "../../api/types";
import { pendingDeletes, useHiddenIds } from "../../ui/pendingDeletes";
import { initials } from "../layout/AppLayout";
import { useAuth } from "../../auth/AuthContext";
import { ActionMenu, ConfirmDialog, Dialog, useRowLink, type MenuItem } from "../../ui/Menu";
import { useToast } from "../../ui/Toast";
import { Failure, PageLoading } from "../dashboard/DashboardPage";
import { formatDate } from "../devices/DeviceBits";
import { LessonsTable } from "../lessons/LessonsPages";
import { AssessmentDialog, GoalsDialog, GoalsPanel, SkillMap, formatDay } from "../skills/SkillBits";


function canManage(role: string | null) { return role === "OWNER" || role === "ADMIN"; }
function fullName(child: Pick<Child, "firstName" | "lastName">) { return [child.firstName, child.lastName].filter(Boolean).join(" "); }
function ageText(birthDate?: string) {
  if (!birthDate) return null;
  const birth = new Date(`${birthDate}T00:00:00`); const now = new Date();
  let age = now.getFullYear() - birth.getFullYear();
  if (now.getMonth() < birth.getMonth() || (now.getMonth() === birth.getMonth() && now.getDate() < birth.getDate())) age--;
  const mod10 = age % 10, mod100 = age % 100;
  return `${age} ${mod10 === 1 && mod100 !== 11 ? "год" : mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14) ? "года" : "лет"}`;
}

const avatarTones = ["green", "blue", "amber", "plum"];
export const avatarTone = (id: string) => avatarTones[[...id].reduce((sum, ch) => sum + ch.charCodeAt(0), 0) % avatarTones.length];
function ChildAvatar({ child, size = "" }: { child: Pick<Child, "id" | "firstName" | "lastName">; size?: string }) { return <span className={`avatar ${size} ${avatarTone(child.id)}`}>{initials(child.firstName, child.lastName)}</span>; }

/** What the list knows about a child from the lesson history: last lesson, who led it, how many. */
function lessonFacts(lessons: Lesson[] | undefined) {
  const byChild = new Map<string, { count: number; last?: Lesson }>();
  (lessons ?? []).filter((lesson) => lesson.status !== "CANCELLED" && lesson.status !== "EXPIRED").forEach((lesson) => {
    const entry = byChild.get(lesson.childId) ?? { count: 0 };
    entry.count += 1;
    if (!entry.last || lesson.startedAt > entry.last.startedAt) entry.last = lesson;
    byChild.set(lesson.childId, entry);
  });
  return byChild;
}
function relativeDay(iso: string) {
  const date = new Date(iso); const today = new Date(); const yesterday = new Date(); yesterday.setDate(today.getDate() - 1);
  const t = new Intl.DateTimeFormat("ru-RU", { hour: "2-digit", minute: "2-digit" }).format(date);
  if (date.toDateString() === today.toDateString()) return `Сегодня, ${t}`;
  if (date.toDateString() === yesterday.toDateString()) return `Вчера, ${t}`;
  return `${new Intl.DateTimeFormat("ru-RU", { day: "numeric", month: "short" }).format(date).replace(".", "")}, ${t}`;
}

/** Archive, restore and delete are shared by the list, its bulk bar and the card menu. */
function useChildActions() {
  const toast = useToast(); const cache = useQueryClient();
  const refresh = () => void cache.invalidateQueries({ queryKey: ["children"] });
  const archive = useMutation({
    mutationFn: async (children: Child[]) => Promise.all(children.map((child) => child.status === "ACTIVE" ? api.archiveChild(child.id) : api.restoreChild(child.id))),
    onSuccess: (results) => { results.forEach((result) => cache.setQueryData(["child", result.id], result)); refresh(); toast.show(results.length > 1 ? `Готово: ${results.length}` : results[0].status === "ARCHIVED" ? `${results[0].firstName} в архиве` : `${results[0].firstName} снова в списке`); },
    onError: (error) => { refresh(); toast.show(messageForError(error), "error"); },
  });
  /** Hidden at once; the request goes out when «Отменить» is no longer offered. */
  const remove = (children: Child[]) => {
    const ids = children.map((child) => child.id);
    pendingDeletes.hide(ids);
    toast.deferred(children.length === 1 ? `${fullName(children[0])} удалён(а)` : `Удалено: ${children.length}`,
      () => void Promise.allSettled(ids.map((id) => api.deleteChild(id))).then((results) => {
        const failed = results.find((result): result is PromiseRejectedResult => result.status === "rejected");
        if (failed) toast.show(messageForError(failed.reason), "error");
        ids.forEach((id) => cache.removeQueries({ queryKey: ["child", id] })); refresh(); pendingDeletes.show(ids);
      }),
      () => pendingDeletes.show(ids));
  };
  return { archive, remove };
}

function childMenu(child: Child, role: string | null, actions: ReturnType<typeof useChildActions>, open: { edit: () => void; remove: () => void }): MenuItem[] {
  if (!canManage(role)) return [];
  const crm = child.source?.crmManaged === true;
  return [
    ...(!crm ? [{ label: "Редактировать данные", onSelect: open.edit }] : []),
    ...(!crm ? [{ label: child.status === "ACTIVE" ? "В архив" : "Вернуть из архива", onSelect: () => actions.archive.mutate([child]), disabled: actions.archive.isPending }] : []),
    "divider",
    { label: "Удалить навсегда", danger: true, onSelect: open.remove },
  ];
}

export function ChildrenPage() {
  const { role } = useAuth(); const [params, setParams] = useSearchParams();
  const [tab, setTab] = useState<"ACTIVE" | "ARCHIVED">("ACTIVE"); const [search, setSearch] = useState(""); const [specialist, setSpecialist] = useState("");
  const [editing, setEditing] = useState<Child | null>(null); const [deleting, setDeleting] = useState<Child[] | null>(null); const [selected, setSelected] = useState<string[]>([]);
  const addOpen = params.get("new") === "1"; const setAddOpen = (value: boolean) => setParams(value ? { new: "1" } : {}, { replace: true });
  const children = useQuery({ queryKey: ["children", "ALL", ""], queryFn: () => api.listChildren({ status: "ALL" }) });
  const lessons = useQuery({ queryKey: ["lessons"], queryFn: () => api.listLessons() });
  const hidden = useHiddenIds(); const actions = useChildActions(); const rowLink = useRowLink();
  const facts = useMemo(() => lessonFacts(lessons.data), [lessons.data]);
  const all = (children.data ?? []).filter((child) => !hidden.has(child.id));
  const activeCount = all.filter((child) => child.status === "ACTIVE").length; const archivedCount = all.length - activeCount;
  const specialists = [...new Set([...facts.values()].map((fact) => fact.last?.specialistName).filter((name): name is string => Boolean(name)))].sort();
  const query = search.trim().toLocaleLowerCase();
  const visible = all.filter((child) => child.status === tab && (!query || fullName(child).toLocaleLowerCase().includes(query)) && (!specialist || facts.get(child.id)?.last?.specialistName === specialist));
  const chosen = visible.filter((child) => selected.includes(child.id));
  const toggle = (id: string) => setSelected((current) => current.includes(id) ? current.filter((item) => item !== id) : [...current, id]);
  const switchTab = (value: typeof tab) => { setTab(value); setSelected([]); };
  const manage = canManage(role);
  return <><div className="page-heading"><div><h1>Дети</h1><p className="muted">{activeCount} {plural(activeCount, "активный", "активных", "активных")} · {archivedCount} в архиве</p></div>
      {manage && <div className="heading-actions"><Link className="secondary-button" to="/settings/integrations/crm">Импорт из CRM</Link><button className="primary-button" onClick={() => setAddOpen(true)}>Добавить ребёнка</button></div>}</div>
    <div className="toolbar"><div className="segmented" role="tablist">{([["ACTIVE", "Активные", activeCount], ["ARCHIVED", "Архив", archivedCount]] as const).map(([value, label, count]) => <button key={value} role="tab" aria-selected={tab === value} className={tab === value ? "active" : ""} onClick={() => switchTab(value)}>{label}<span>{count}</span></button>)}</div>
      <div className="heading-actions"><label className="search"><span className="sr-only">Поиск ребёнка</span><input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Имя ребёнка" /></label>
        {specialists.length > 0 && <label className="search"><span className="sr-only">Специалист</span><select className="plain-select" value={specialist} onChange={(event) => setSpecialist(event.target.value)}><option value="">Специалист: все</option>{specialists.map((name) => <option key={name} value={name}>{name}</option>)}</select></label>}</div></div>
    <section className="panel">
      {manage && chosen.length > 0 && <div className="bulk-bar"><input type="checkbox" checked aria-label="Снять выделение" onChange={() => setSelected([])} /><strong>Выбрано: {chosen.length}</strong><span className="spacer" />
        {tab === "ACTIVE" ? <button className="secondary-button" onClick={() => { actions.archive.mutate(chosen.filter((child) => !child.source?.crmManaged)); setSelected([]); }}>В архив</button>
          : <button className="secondary-button" onClick={() => { actions.archive.mutate(chosen.filter((child) => !child.source?.crmManaged)); setSelected([]); }}>Восстановить</button>}
        <button className="danger-button" onClick={() => setDeleting(chosen)}>Удалить навсегда</button></div>}
      {children.isLoading ? <PageLoading /> : children.isError ? <Failure message={messageForError(children.error)} onRetry={() => void children.refetch()} /> : visible.length
        ? <div className="table-wrap"><table><thead><tr>{manage && <th style={{ width: 20 }}><input type="checkbox" aria-label="Выбрать всех" checked={chosen.length === visible.length} onChange={(event) => setSelected(event.target.checked ? visible.map((child) => child.id) : [])} /></th>}<th>Ребёнок</th><th>Специалист</th><th>Последнее занятие</th><th>Занятия</th><th>Источник</th><th><span className="sr-only">Действия</span></th></tr></thead><tbody>{visible.map((child) => { const fact = facts.get(child.id); return <tr key={child.id} {...rowLink(`/children/${child.id}`)}>
          {manage && <td><input type="checkbox" aria-label={`Выбрать: ${fullName(child)}`} checked={selected.includes(child.id)} onChange={() => toggle(child.id)} /></td>}
          <td><span className="person"><ChildAvatar child={child} /><span><strong>{fullName(child)}</strong><small>{ageText(child.birthDate) ?? "возраст не указан"}</small></span></span></td>
          <td>{fact?.last?.specialistName ?? "—"}</td><td>{fact?.last ? relativeDay(fact.last.startedAt) : <span className="muted">Ещё не было</span>}</td>
          <td><span className="mini-progress"><i><b style={{ width: `${Math.min(100, (fact?.count ?? 0) * 5)}%` }} /></i><span>{fact?.count ?? 0} {plural(fact?.count ?? 0, "занятие", "занятия", "занятий")}</span></span></td>
          <td className="muted">{child.source ? "CRM" : "Вручную"}</td>
          <td className="menu-cell"><span className="heading-actions">{tab === "ARCHIVED" && manage && !child.source?.crmManaged && <button className="text-button" onClick={() => actions.archive.mutate([child])}>Восстановить</button>}<ActionMenu label={`Действия: ${fullName(child)}`} items={childMenu(child, role, actions, { edit: () => setEditing(child), remove: () => setDeleting([child]) })} /></span></td></tr>; })}</tbody></table></div>
        : <div className="empty-state"><strong>{search || specialist ? "Ничего не найдено" : tab === "ARCHIVED" ? "В архиве пока никого нет" : "Детей пока нет"}</strong><p>{manage ? "Создайте профиль ребёнка, чтобы он появился в списке и был доступен специалисту на планшете." : "Обратитесь к администратору центра, чтобы добавить ребёнка."}</p>{manage && !search && tab === "ACTIVE" && <button className="primary-button" onClick={() => setAddOpen(true)}>Добавить ребёнка</button>}</div>}</section>
    {addOpen && <ChildDialog onClose={() => setAddOpen(false)} />}
    {editing && <ChildDialog child={editing} onClose={() => setEditing(null)} />}
    {deleting && <ConfirmDialog title="Удалить навсегда?" text={deleting.length === 1 ? `${fullName(deleting[0])} пропадёт из списков. Прошедшие занятия останутся в истории.` : `${deleting.length} ${plural(deleting.length, "ребёнок пропадёт", "ребёнка пропадут", "детей пропадут")} из списков. Прошедшие занятия останутся в истории.`} onConfirm={() => { actions.remove(deleting); setDeleting(null); setSelected([]); }} onClose={() => setDeleting(null)} />}
  </>;
}

function ChildDialog({ child, onClose }: { child?: Child; onClose: () => void }) {
  const toast = useToast(); const cache = useQueryClient();
  const [firstName, setFirstName] = useState(child?.firstName ?? ""); const [lastName, setLastName] = useState(child?.lastName ?? ""); const [birthDate, setBirthDate] = useState(child?.birthDate ?? "");
  const save = useMutation({
    mutationFn: () => child ? api.updateChild(child.id, { firstName, lastName, birthDate }) : api.createChild({ firstName, lastName, birthDate }),
    onSuccess: (result) => { void cache.invalidateQueries({ queryKey: ["children"] }); cache.setQueryData(["child", result.id], result); toast.show(child ? "Данные сохранены" : "Ребёнок добавлен"); onClose(); },
    onError: (error) => toast.show(messageForError(error), "error"),
  });
  return <Dialog title={child ? "Данные ребёнка" : "Добавить ребёнка"} onClose={onClose}><form className="form-stack" onSubmit={(event) => { event.preventDefault(); save.mutate(); }}><label className="field"><span>Имя</span><input autoFocus value={firstName} onChange={(event) => setFirstName(event.target.value)} required maxLength={100} /></label><label className="field"><span>Фамилия</span><input value={lastName} onChange={(event) => setLastName(event.target.value)} maxLength={100} /></label><label className="field"><span>Дата рождения</span><input type="date" value={birthDate} onChange={(event) => setBirthDate(event.target.value)} /></label><div className="dialog-actions end"><button type="button" className="secondary-button" onClick={onClose}>Отмена</button><button className="primary-button" disabled={!firstName.trim() || save.isPending}>{save.isPending ? "Сохраняем…" : child ? "Сохранить" : "Добавить"}</button></div></form></Dialog>;
}

type Tab = "skills" | "lessons" | "assessments" | "data";

export function ChildDetailsPage() {
  const { childId = "" } = useParams(); const { role } = useAuth(); const navigate = useNavigate(); const toast = useToast(); const cache = useQueryClient();
  const [tab, setTab] = useState<Tab>("skills"); const [editing, setEditing] = useState(false); const [deleting, setDeleting] = useState(false); const [assessing, setAssessing] = useState(false); const [editingGoals, setEditingGoals] = useState(false);
  const child = useQuery({ queryKey: ["child", childId], queryFn: () => api.getChild(childId) });
  const skills = useQuery({ queryKey: ["child-skills", childId], queryFn: () => api.childSkills(childId), enabled: Boolean(childId) });
  const lessons = useQuery({ queryKey: ["child-lessons", childId], queryFn: () => api.childLessons(childId), enabled: Boolean(childId) });
  const assessments = useQuery({ queryKey: ["skill-assessments", childId], queryFn: () => api.skillAssessments(childId), enabled: Boolean(childId) });
  const actions = useChildActions(); const hidden = useHiddenIds();
  const toggleGoal = useMutation({
    mutationFn: (skillId: string) => { const active = (skills.data?.goals ?? []).filter((goal) => goal.status === "ACTIVE").map((goal) => goal.skillId); return api.replaceSkillGoals(childId, active.includes(skillId) ? active.filter((id) => id !== skillId) : [...active, skillId]); },
    onSuccess: () => void cache.invalidateQueries({ queryKey: ["child-skills", childId] }), onError: (error) => toast.show(messageForError(error), "error"),
  });
  const syncCrm = useMutation({
    mutationFn: () => api.syncChildSkillsFromCrm(childId),
    onSuccess: (result) => { void cache.invalidateQueries({ queryKey: ["child-skills", childId] }); void cache.invalidateQueries({ queryKey: ["skill-assessments", childId] });
      toast.show(result.status === "UPDATED" ? `Оценки из CRM загружены: ${result.imported}${result.skipped ? `, пропущено ${result.skipped}` : ""}` : result.status === "UNCHANGED" ? "В CRM нет новых оценок" : "В CRM у ребёнка пока нет оценок ABLLS"); },
    onError: (error) => toast.show(messageForError(error), "error"),
  });
  const removeAssessment = useMutation({ mutationFn: (id: string) => api.deleteSkillAssessment(childId, id), onSuccess: () => { void cache.invalidateQueries({ queryKey: ["skill-assessments", childId] }); void cache.invalidateQueries({ queryKey: ["child-skills", childId] }); toast.show("Оценка удалена"); }, onError: (error) => toast.show(messageForError(error), "error") });
  if (child.isLoading) return <PageLoading />;
  if (hidden.has(childId)) return <Navigate to="/children" replace />;
  if (child.isError || !child.data) return <Failure message={child.isError ? messageForError(child.error) : "Ребёнок не найден."} onRetry={() => void child.refetch()} />;
  const item = child.data; const age = ageText(item.birthDate); const lessonCount = lessons.data?.length;
  const leadBy = lessons.data?.reduce<Lesson | undefined>((latest, lesson) => !latest || lesson.startedAt > latest.startedAt ? lesson : latest, undefined)?.specialistName;
  const tabs: Array<[Tab, string, number | undefined]> = [["skills", "Навыки", undefined], ["lessons", "Занятия", lessonCount], ["assessments", "Оценки", assessments.data?.length], ["data", "Данные", undefined]];
  return <>
    <Link className="back-link" to="/children">← Дети</Link>
    <div className="page-heading"><div className="person"><ChildAvatar child={item} size="large" /><span><h1 style={{ margin: 0 }}>{fullName(item)} {item.status === "ARCHIVED" && <CatalogBadge status={item.status} />}</h1><p className="muted" style={{ margin: ".2rem 0 0" }}>{[age, leadBy ? `ведёт ${leadBy}` : null, lessonCount !== undefined ? `${lessonCount} ${plural(lessonCount, "занятие", "занятия", "занятий")}` : null].filter(Boolean).join(" · ") || " "}</p></span></div>
      <div className="heading-actions">{skills.data && <button className="primary-button" onClick={() => setAssessing(true)}>Провести оценку</button>}<ActionMenu label="Управление профилем" items={childMenu(item, role, actions, { edit: () => setEditing(true), remove: () => setDeleting(true) })} /></div></div>
    <div className="tabs" role="tablist">{tabs.map(([value, label, count]) => <button role="tab" aria-selected={tab === value} key={value} className={tab === value ? "active" : ""} onClick={() => setTab(value)}>{label}{count ? <small>{count}</small> : null}</button>)}</div>
    {tab === "skills" && (skills.isLoading ? <PageLoading /> : skills.isError || !skills.data ? <Failure message={messageForError(skills.error)} onRetry={() => void skills.refetch()} /> :
      <div className="skill-layout"><SkillMap profile={skills.data} onToggleGoal={(id) => toggleGoal.mutate(id)} goalPending={toggleGoal.isPending} onSyncCrm={() => syncCrm.mutate()} syncPending={syncCrm.isPending} />
        <div className="side-stack"><GoalsPanel profile={skills.data} onEdit={() => setEditingGoals(true)} />
          <section className="panel"><h2>Оценка</h2>{skills.data.lastAssessment ? <><p style={{ margin: ".6rem 0 .2rem" }}><span className="muted">Последняя:</span> {formatDay(skills.data.lastAssessment.assessedOn)}{skills.data.lastAssessment.specialistName ? `, ${skills.data.lastAssessment.specialistName}` : ""}</p><p style={{ margin: 0 }}><span className="muted">Следующая:</span> до {formatDay(nextMonth(skills.data.lastAssessment.assessedOn))}</p></> : <p className="muted" style={{ marginTop: ".6rem" }}>Ещё не проводилась.</p>}
            <p className="muted" style={{ fontSize: ".85rem", margin: "1rem 0 0" }}>Оценивать можно не все навыки сразу: у каждого навыка учитывается последняя отметка.</p></section></div></div>)}
    {tab === "lessons" && <section className="panel">{lessons.isLoading ? <p className="muted">Загружаем…</p> : lessons.data?.length ? <LessonsTable lessons={lessons.data} /> : <div className="empty-inline">Занятий пока нет</div>}</section>}
    {tab === "assessments" && <section className="panel">{assessments.isLoading ? <p className="muted">Загружаем…</p> : assessments.data?.length
      ? <div className="table-wrap"><table><thead><tr><th>Дата</th><th>Специалист</th><th>Навыков оценено</th><th>Комментарий</th><th /></tr></thead><tbody>{assessments.data.map((assessment) => <tr key={assessment.id}><td><strong>{formatDay(assessment.assessedOn)}</strong></td><td>{assessment.source === "CRM" ? "из CRM" : assessment.specialistName ?? "—"}</td><td>{assessment.scoredCount}</td><td style={{ whiteSpace: "normal" }}>{assessment.note ?? "—"}</td><td className="menu-cell"><ActionMenu items={[{ label: "Удалить оценку", danger: true, onSelect: () => { if (window.confirm("Удалить эту оценку?")) removeAssessment.mutate(assessment.id); } }]} /></td></tr>)}</tbody></table></div>
      : <div className="empty-state"><strong>Оценок пока нет</strong><p>Первая оценка покажет, какие навыки ребёнок уже освоил.</p>{skills.data && <button className="primary-button" onClick={() => setAssessing(true)}>Провести оценку</button>}</div>}</section>}
    {tab === "data" && <section className="panel narrow"><dl className="details"><dt>Имя</dt><dd>{item.firstName}</dd><dt>Фамилия</dt><dd>{item.lastName ?? "—"}</dd><dt>Дата рождения</dt><dd>{item.birthDate ? formatDay(item.birthDate) : "—"}</dd><dt>Добавлен</dt><dd>{formatDate(item.createdAt)}</dd><dt>Статус</dt><dd><CatalogBadge status={item.status} /></dd>{item.source && <><dt>Источник</dt><dd>{item.source.provider}{item.source.integrationStatus !== "ACTIVE" ? " · CRM отключена" : ""}</dd><dt>Синхронизация</dt><dd>{formatDate(item.source.lastSyncedAt)}</dd></>}</dl>{item.source?.crmManaged && <p className="inline-note">Имя, фамилия, дата рождения и статус управляются CRM.</p>}</section>}
    {editing && <ChildDialog child={item} onClose={() => setEditing(false)} />}
    {deleting && <ConfirmDialog title="Удалить навсегда?" text={`${fullName(item)} пропадёт из списков. Прошедшие занятия останутся в истории.`} onConfirm={() => { setDeleting(false); actions.remove([item]); navigate("/children", { replace: true }); }} onClose={() => setDeleting(false)} />}
    {assessing && skills.data && <AssessmentDialog childId={childId} profile={skills.data} onClose={() => setAssessing(false)} />}
    {editingGoals && skills.data && <GoalsDialog childId={childId} profile={skills.data} onClose={() => setEditingGoals(false)} />}
  </>;
}

function plural(count: number, one: string, few: string, many: string) { const mod10 = count % 10, mod100 = count % 100; return mod10 === 1 && mod100 !== 11 ? one : mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14) ? few : many; }
function nextMonth(day: string) { const date = new Date(`${day}T00:00:00`); date.setMonth(date.getMonth() + 1); return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`; }

export function CatalogBadge({ status }: { status: CatalogStatus }) { return <span className={`status-badge ${status === "ACTIVE" ? "online" : "muted-badge"}`}>{status === "ACTIVE" ? "Активен" : "В архиве"}</span>; }
