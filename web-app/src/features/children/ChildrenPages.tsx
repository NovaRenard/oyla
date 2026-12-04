import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { api, messageForError } from "../../api/client";
import type { CatalogStatus, Child } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { ActionMenu, ConfirmDialog, Dialog, useRowLink, type MenuItem } from "../../ui/Menu";
import { useToast } from "../../ui/Toast";
import { Failure, PageLoading } from "../dashboard/DashboardPage";
import { formatDate } from "../devices/DeviceBits";
import { LessonsTable } from "../lessons/LessonsPages";
import { AssessmentDialog, GoalsDialog, GoalsPanel, SkillMap, formatDay } from "../skills/SkillBits";

type Filter = "ACTIVE" | "ARCHIVED" | "ALL";
const filterLabels: Record<Filter, string> = { ACTIVE: "Активные", ARCHIVED: "Архив", ALL: "Все" };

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

/** Archive, restore and delete are shared by the list menu and the card menu. */
function useChildActions(onDeleted?: () => void) {
  const toast = useToast(); const cache = useQueryClient();
  const refresh = (child?: Child) => { void cache.invalidateQueries({ queryKey: ["children"] }); if (child) cache.setQueryData(["child", child.id], child); };
  const archive = useMutation({ mutationFn: (child: Child) => child.status === "ACTIVE" ? api.archiveChild(child.id) : api.restoreChild(child.id), onSuccess: (result) => { refresh(result); toast.show(result.status === "ARCHIVED" ? `${result.firstName} в архиве` : `${result.firstName} снова в списке`); }, onError: (error) => toast.show(messageForError(error), "error") });
  const remove = useMutation({ mutationFn: (child: Child) => api.deleteChild(child.id), onSuccess: (_, child) => { cache.removeQueries({ queryKey: ["child", child.id] }); refresh(); toast.show(`${fullName(child)} удалён(а)`); onDeleted?.(); }, onError: (error) => toast.show(messageForError(error), "error") });
  return { archive, remove };
}

function childMenu(child: Child, role: string | null, actions: ReturnType<typeof useChildActions>, open: { edit: () => void; remove: () => void }): MenuItem[] {
  if (!canManage(role)) return [];
  const crm = child.source?.crmManaged === true;
  return [
    ...(!crm ? [{ label: "Редактировать данные", onSelect: open.edit }] : []),
    ...(!crm ? [{ label: child.status === "ACTIVE" ? "В архив" : "Вернуть из архива", onSelect: () => actions.archive.mutate(child), disabled: actions.archive.isPending }] : []),
    "divider",
    { label: "Удалить навсегда", danger: true, onSelect: open.remove },
  ];
}

export function ChildrenPage() {
  const { role } = useAuth(); const [filter, setFilter] = useState<Filter>("ACTIVE"); const [search, setSearch] = useState("");
  const [addOpen, setAddOpen] = useState(false); const [editing, setEditing] = useState<Child | null>(null); const [deleting, setDeleting] = useState<Child | null>(null);
  const children = useQuery({ queryKey: ["children", filter, search], queryFn: () => api.listChildren({ status: filter, search }) });
  const actions = useChildActions(() => setDeleting(null)); const rowLink = useRowLink();
  return <><div className="page-heading"><div><p className="eyebrow">Дети</p><h1>Дети центра</h1><p className="muted">Нажмите на ребёнка, чтобы открыть его карту навыков.</p></div>{canManage(role) && <button className="primary-button" onClick={() => setAddOpen(true)}>+ Добавить ребёнка</button>}</div>
    <section className="panel"><div className="toolbar"><div className="filter-row">{(Object.keys(filterLabels) as Filter[]).map((value) => <button className={filter === value ? "filter active" : "filter"} key={value} onClick={() => setFilter(value)}>{filterLabels[value]}</button>)}</div><label className="search"><span className="sr-only">Поиск ребёнка</span><input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Поиск по имени" /></label></div>
      {children.isLoading ? <PageLoading /> : children.isError ? <Failure message={messageForError(children.error)} onRetry={() => void children.refetch()} /> : children.data?.length
        ? <div className="table-wrap"><table><thead><tr><th>Ребёнок</th><th>Возраст</th><th>Статус</th><th>Добавлен</th><th><span className="sr-only">Действия</span></th></tr></thead><tbody>{children.data.map((child) => <tr key={child.id} {...rowLink(`/children/${child.id}`)}>
          <td><strong>{fullName(child)}</strong></td><td>{ageText(child.birthDate) ?? "—"}</td><td><CatalogBadge status={child.status} /></td><td>{formatDate(child.createdAt)}</td>
          <td className="menu-cell"><ActionMenu label={`Действия: ${fullName(child)}`} items={childMenu(child, role, actions, { edit: () => setEditing(child), remove: () => setDeleting(child) })} /></td></tr>)}</tbody></table></div>
        : <div className="empty-state"><strong>{search ? "Ничего не найдено" : filter === "ARCHIVED" ? "В архиве пока никого нет" : "Детей пока нет"}</strong><p>{canManage(role) ? "Создайте профиль ребёнка, чтобы он появился в списке и был доступен специалисту на планшете." : "Обратитесь к администратору центра, чтобы добавить ребёнка."}</p>{canManage(role) && !search && filter !== "ARCHIVED" && <button className="primary-button" onClick={() => setAddOpen(true)}>Добавить ребёнка</button>}</div>}</section>
    {addOpen && <ChildDialog onClose={() => setAddOpen(false)} />}
    {editing && <ChildDialog child={editing} onClose={() => setEditing(null)} />}
    {deleting && <ConfirmDialog title="Удалить навсегда?" text={`${fullName(deleting)} пропадёт из списков. Прошедшие занятия останутся в истории.`} pending={actions.remove.isPending} onConfirm={() => actions.remove.mutate(deleting)} onClose={() => setDeleting(null)} />}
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
  const actions = useChildActions(() => navigate("/children", { replace: true }));
  const toggleGoal = useMutation({
    mutationFn: (skillId: string) => { const active = (skills.data?.goals ?? []).filter((goal) => goal.status === "ACTIVE").map((goal) => goal.skillId); return api.replaceSkillGoals(childId, active.includes(skillId) ? active.filter((id) => id !== skillId) : [...active, skillId]); },
    onSuccess: () => void cache.invalidateQueries({ queryKey: ["child-skills", childId] }), onError: (error) => toast.show(messageForError(error), "error"),
  });
  const removeAssessment = useMutation({ mutationFn: (id: string) => api.deleteSkillAssessment(childId, id), onSuccess: () => { void cache.invalidateQueries({ queryKey: ["skill-assessments", childId] }); void cache.invalidateQueries({ queryKey: ["child-skills", childId] }); toast.show("Оценка удалена"); }, onError: (error) => toast.show(messageForError(error), "error") });
  if (child.isLoading) return <PageLoading />;
  if (child.isError || !child.data) return <Failure message={child.isError ? messageForError(child.error) : "Ребёнок не найден."} onRetry={() => void child.refetch()} />;
  const item = child.data; const age = ageText(item.birthDate); const lessonCount = lessons.data?.length;
  const tabs: Array<[Tab, string, number | undefined]> = [["skills", "Навыки", undefined], ["lessons", "Занятия", lessonCount], ["assessments", "Оценки", assessments.data?.length], ["data", "Данные", undefined]];
  return <>
    <Link className="back-link" to="/children">← Дети</Link>
    <div className="page-heading"><div><h1>{fullName(item)} {item.status === "ARCHIVED" && <CatalogBadge status={item.status} />}</h1><p className="muted">{[age, lessonCount !== undefined ? `${lessonCount} ${plural(lessonCount, "занятие", "занятия", "занятий")}` : null].filter(Boolean).join(" · ") || " "}</p></div>
      <div className="heading-actions">{skills.data && <button className="primary-button" onClick={() => setAssessing(true)}>Провести оценку</button>}<ActionMenu label="Управление профилем" items={childMenu(item, role, actions, { edit: () => setEditing(true), remove: () => setDeleting(true) })} /></div></div>
    <div className="tabs" role="tablist">{tabs.map(([value, label, count]) => <button role="tab" aria-selected={tab === value} key={value} className={tab === value ? "active" : ""} onClick={() => setTab(value)}>{label}{count ? <small>{count}</small> : null}</button>)}</div>
    {tab === "skills" && (skills.isLoading ? <PageLoading /> : skills.isError || !skills.data ? <Failure message={messageForError(skills.error)} onRetry={() => void skills.refetch()} /> :
      <div className="skill-layout"><SkillMap profile={skills.data} onToggleGoal={(id) => toggleGoal.mutate(id)} goalPending={toggleGoal.isPending} />
        <div className="side-stack"><GoalsPanel profile={skills.data} onEdit={() => setEditingGoals(true)} />
          <section className="panel"><h2>Оценка</h2>{skills.data.lastAssessment ? <><p style={{ margin: ".6rem 0 .2rem" }}><span className="muted">Последняя:</span> {formatDay(skills.data.lastAssessment.assessedOn)}{skills.data.lastAssessment.specialistName ? `, ${skills.data.lastAssessment.specialistName}` : ""}</p><p style={{ margin: 0 }}><span className="muted">Следующая:</span> до {formatDay(nextMonth(skills.data.lastAssessment.assessedOn))}</p></> : <p className="muted" style={{ marginTop: ".6rem" }}>Ещё не проводилась.</p>}
            <p className="muted" style={{ fontSize: ".85rem", margin: "1rem 0 0" }}>Оценивать можно не все навыки сразу: у каждого навыка учитывается последняя отметка.</p></section></div></div>)}
    {tab === "lessons" && <section className="panel">{lessons.isLoading ? <p className="muted">Загружаем…</p> : lessons.data?.length ? <LessonsTable lessons={lessons.data} /> : <div className="empty-inline">Занятий пока нет</div>}</section>}
    {tab === "assessments" && <section className="panel">{assessments.isLoading ? <p className="muted">Загружаем…</p> : assessments.data?.length
      ? <div className="table-wrap"><table><thead><tr><th>Дата</th><th>Специалист</th><th>Навыков оценено</th><th>Комментарий</th><th /></tr></thead><tbody>{assessments.data.map((assessment) => <tr key={assessment.id}><td><strong>{formatDay(assessment.assessedOn)}</strong></td><td>{assessment.specialistName ?? "—"}</td><td>{assessment.scoredCount}</td><td style={{ whiteSpace: "normal" }}>{assessment.note ?? "—"}</td><td className="menu-cell"><ActionMenu items={[{ label: "Удалить оценку", danger: true, onSelect: () => { if (window.confirm("Удалить эту оценку?")) removeAssessment.mutate(assessment.id); } }]} /></td></tr>)}</tbody></table></div>
      : <div className="empty-state"><strong>Оценок пока нет</strong><p>Первая оценка покажет, какие навыки ребёнок уже освоил.</p>{skills.data && <button className="primary-button" onClick={() => setAssessing(true)}>Провести оценку</button>}</div>}</section>}
    {tab === "data" && <section className="panel narrow"><dl className="details"><dt>Имя</dt><dd>{item.firstName}</dd><dt>Фамилия</dt><dd>{item.lastName ?? "—"}</dd><dt>Дата рождения</dt><dd>{item.birthDate ? formatDay(item.birthDate) : "—"}</dd><dt>Добавлен</dt><dd>{formatDate(item.createdAt)}</dd><dt>Статус</dt><dd><CatalogBadge status={item.status} /></dd>{item.source && <><dt>Источник</dt><dd>{item.source.provider}{item.source.integrationStatus !== "ACTIVE" ? " · CRM отключена" : ""}</dd><dt>Синхронизация</dt><dd>{formatDate(item.source.lastSyncedAt)}</dd></>}</dl>{item.source?.crmManaged && <p className="inline-note">Имя, фамилия, дата рождения и статус управляются CRM.</p>}</section>}
    {editing && <ChildDialog child={item} onClose={() => setEditing(false)} />}
    {deleting && <ConfirmDialog title="Удалить навсегда?" text={`${fullName(item)} пропадёт из списков. Прошедшие занятия останутся в истории.`} pending={actions.remove.isPending} onConfirm={() => actions.remove.mutate(item)} onClose={() => setDeleting(false)} />}
    {assessing && skills.data && <AssessmentDialog childId={childId} profile={skills.data} onClose={() => setAssessing(false)} />}
    {editingGoals && skills.data && <GoalsDialog childId={childId} profile={skills.data} onClose={() => setEditingGoals(false)} />}
  </>;
}

function plural(count: number, one: string, few: string, many: string) { const mod10 = count % 10, mod100 = count % 100; return mod10 === 1 && mod100 !== 11 ? one : mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14) ? few : many; }
function nextMonth(day: string) { const date = new Date(`${day}T00:00:00`); date.setMonth(date.getMonth() + 1); return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`; }

export function CatalogBadge({ status }: { status: CatalogStatus }) { return <span className={`status-badge ${status === "ACTIVE" ? "online" : "muted-badge"}`}>{status === "ACTIVE" ? "Активен" : "В архиве"}</span>; }
