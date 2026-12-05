import { initials } from "../layout/AppLayout";
import { avatarTone } from "../children/ChildrenPages";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { api, messageForError } from "../../api/client";
import type { Specialist } from "../../api/types";
import { useAuth } from "../../auth/AuthContext";
import { ActionMenu, ConfirmDialog, Dialog, useRowLink, type MenuItem } from "../../ui/Menu";
import { useToast } from "../../ui/Toast";
import { Failure, PageLoading } from "../dashboard/DashboardPage";
import { formatDate } from "../devices/DeviceBits";
import { CatalogBadge } from "../children/ChildrenPages";
import { LessonsTable } from "../lessons/LessonsPages";

type Filter = "ACTIVE" | "ARCHIVED" | "ALL";
const filterLabels: Record<Filter, string> = { ACTIVE: "Активные", ARCHIVED: "Архив", ALL: "Все" };
const canManage = (role: string | null) => role === "OWNER" || role === "ADMIN";
const fullName = (specialist: Pick<Specialist, "firstName" | "lastName">) => [specialist.firstName, specialist.lastName].filter(Boolean).join(" ");

function useSpecialistActions(onDeleted?: () => void) {
  const toast = useToast(); const cache = useQueryClient();
  const refresh = (item?: Specialist) => { void cache.invalidateQueries({ queryKey: ["specialists"] }); if (item) cache.setQueryData(["specialist", item.id], item); };
  const archive = useMutation({ mutationFn: (item: Specialist) => item.status === "ACTIVE" ? api.archiveSpecialist(item.id) : api.restoreSpecialist(item.id), onSuccess: (result) => { refresh(result); toast.show(result.status === "ARCHIVED" ? `${fullName(result)} в архиве` : `${fullName(result)} снова в списке`); }, onError: (error) => toast.show(messageForError(error), "error") });
  const remove = useMutation({ mutationFn: (item: Specialist) => api.deleteSpecialist(item.id), onSuccess: (_, item) => { cache.removeQueries({ queryKey: ["specialist", item.id] }); refresh(); toast.show(`${fullName(item)} удалён(а)`); onDeleted?.(); }, onError: (error) => toast.show(messageForError(error), "error") });
  return { archive, remove };
}

function specialistMenu(item: Specialist, role: string | null, actions: ReturnType<typeof useSpecialistActions>, open: { edit: () => void; remove: () => void }): MenuItem[] {
  if (!canManage(role)) return [];
  return [
    { label: "Редактировать данные", onSelect: open.edit },
    { label: item.status === "ACTIVE" ? "В архив" : "Вернуть из архива", onSelect: () => actions.archive.mutate(item), disabled: actions.archive.isPending },
    "divider",
    { label: "Удалить навсегда", danger: true, onSelect: open.remove },
  ];
}

export function SpecialistsPage() {
  const { role } = useAuth(); const [filter, setFilter] = useState<Filter>("ACTIVE"); const [search, setSearch] = useState("");
  const [addOpen, setAddOpen] = useState(false); const [editing, setEditing] = useState<Specialist | null>(null); const [deleting, setDeleting] = useState<Specialist | null>(null);
  const specialists = useQuery({ queryKey: ["specialists", filter, search], queryFn: () => api.listSpecialists({ status: filter, search }) });
  const actions = useSpecialistActions(() => setDeleting(null)); const rowLink = useRowLink();
  return <><div className="page-heading"><div><h1>Специалисты центра</h1><p className="muted">Сотрудники, которые проводят занятия.</p></div>{canManage(role) && <button className="primary-button" onClick={() => setAddOpen(true)}>+ Добавить специалиста</button>}</div>
    <section className="panel"><div className="toolbar"><div className="filter-row">{(Object.keys(filterLabels) as Filter[]).map((value) => <button className={filter === value ? "filter active" : "filter"} key={value} onClick={() => setFilter(value)}>{filterLabels[value]}</button>)}</div><label className="search"><span className="sr-only">Поиск специалиста</span><input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Поиск по имени или специализации" /></label></div>
      {specialists.isLoading ? <PageLoading /> : specialists.isError ? <Failure message={messageForError(specialists.error)} onRetry={() => void specialists.refetch()} /> : specialists.data?.length
        ? <div className="table-wrap"><table><thead><tr><th>Специалист</th><th>Специализация</th><th>Статус</th><th><span className="sr-only">Действия</span></th></tr></thead><tbody>{specialists.data.map((item) => <tr key={item.id} {...rowLink(`/specialists/${item.id}`)}>
          <td><span className="person"><span className={`avatar small ${avatarTone(item.id)}`}>{initials(item.firstName, item.lastName)}</span><strong>{fullName(item)}</strong></span></td><td>{item.specialization ?? "—"}</td><td><CatalogBadge status={item.status} /></td>
          <td className="menu-cell"><ActionMenu label={`Действия: ${fullName(item)}`} items={specialistMenu(item, role, actions, { edit: () => setEditing(item), remove: () => setDeleting(item) })} /></td></tr>)}</tbody></table></div>
        : <div className="empty-state"><strong>{search ? "Ничего не найдено" : filter === "ARCHIVED" ? "В архиве пока никого нет" : "Специалистов пока нет"}</strong><p>{canManage(role) ? "Добавьте специалиста, чтобы его можно было выбрать перед началом занятия." : "Обратитесь к администратору центра, чтобы добавить специалиста."}</p>{canManage(role) && !search && filter !== "ARCHIVED" && <button className="primary-button" onClick={() => setAddOpen(true)}>Добавить специалиста</button>}</div>}</section>
    {addOpen && <SpecialistDialog onClose={() => setAddOpen(false)} />}
    {editing && <SpecialistDialog specialist={editing} onClose={() => setEditing(null)} />}
    {deleting && <ConfirmDialog title="Удалить навсегда?" text={`${fullName(deleting)} пропадёт из списков. Проведённые занятия останутся в истории.`} pending={actions.remove.isPending} onConfirm={() => actions.remove.mutate(deleting)} onClose={() => setDeleting(null)} />}
  </>;
}

function SpecialistDialog({ specialist, onClose }: { specialist?: Specialist; onClose: () => void }) {
  const toast = useToast(); const cache = useQueryClient();
  const [firstName, setFirstName] = useState(specialist?.firstName ?? ""); const [lastName, setLastName] = useState(specialist?.lastName ?? ""); const [specialization, setSpecialization] = useState(specialist?.specialization ?? "");
  const save = useMutation({
    mutationFn: () => specialist ? api.updateSpecialist(specialist.id, { firstName, lastName, specialization }) : api.createSpecialist({ firstName, lastName, specialization }),
    onSuccess: (result) => { void cache.invalidateQueries({ queryKey: ["specialists"] }); cache.setQueryData(["specialist", result.id], result); toast.show(specialist ? "Данные сохранены" : "Специалист добавлен"); onClose(); },
    onError: (error) => toast.show(messageForError(error), "error"),
  });
  return <Dialog title={specialist ? "Данные специалиста" : "Добавить специалиста"} onClose={onClose}><form className="form-stack" onSubmit={(event) => { event.preventDefault(); save.mutate(); }}><label className="field"><span>Имя</span><input autoFocus value={firstName} onChange={(event) => setFirstName(event.target.value)} required maxLength={100} /></label><label className="field"><span>Фамилия</span><input value={lastName} onChange={(event) => setLastName(event.target.value)} maxLength={100} /></label><label className="field"><span>Специализация</span><input value={specialization} onChange={(event) => setSpecialization(event.target.value)} maxLength={160} placeholder="Например, логопед" /></label><div className="dialog-actions end"><button type="button" className="secondary-button" onClick={onClose}>Отмена</button><button className="primary-button" disabled={!firstName.trim() || save.isPending}>{save.isPending ? "Сохраняем…" : specialist ? "Сохранить" : "Добавить"}</button></div></form></Dialog>;
}

export function SpecialistDetailsPage() {
  const { specialistId = "" } = useParams(); const { role } = useAuth(); const navigate = useNavigate();
  const [editing, setEditing] = useState(false); const [deleting, setDeleting] = useState(false);
  const specialist = useQuery({ queryKey: ["specialist", specialistId], queryFn: () => api.getSpecialist(specialistId) });
  const lessons = useQuery({ queryKey: ["specialist-lessons", specialistId], queryFn: () => api.specialistLessons(specialistId), enabled: Boolean(specialistId) });
  const actions = useSpecialistActions(() => navigate("/specialists", { replace: true }));
  if (specialist.isLoading) return <PageLoading />;
  if (specialist.isError || !specialist.data) return <Failure message={specialist.isError ? messageForError(specialist.error) : "Специалист не найден."} onRetry={() => void specialist.refetch()} />;
  const item = specialist.data;
  return <><Link className="back-link" to="/specialists">← Специалисты</Link>
    <div className="page-heading"><div><h1>{fullName(item)} {item.status === "ARCHIVED" && <CatalogBadge status={item.status} />}</h1><p className="muted">{item.specialization ?? "Специализация не указана"} · добавлен {formatDate(item.createdAt)}</p></div>
      <ActionMenu label="Управление профилем" items={specialistMenu(item, role, actions, { edit: () => setEditing(true), remove: () => setDeleting(true) })} /></div>
    <section className="panel"><h2>Проведённые занятия</h2>{lessons.isLoading ? <p className="muted">Загружаем…</p> : lessons.data?.length ? <LessonsTable lessons={lessons.data} /> : <div className="empty-inline">Занятий пока нет</div>}</section>
    {editing && <SpecialistDialog specialist={item} onClose={() => setEditing(false)} />}
    {deleting && <ConfirmDialog title="Удалить навсегда?" text={`${fullName(item)} пропадёт из списков. Проведённые занятия останутся в истории.`} pending={actions.remove.isPending} onConfirm={() => actions.remove.mutate(item)} onClose={() => setDeleting(false)} />}
  </>;
}
