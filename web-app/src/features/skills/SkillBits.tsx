import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useMemo, useState } from "react";
import { api, messageForError } from "../../api/client";
import type { ChildSkill, ChildSkillCategory, ChildSkillProfile, SkillCategory, SkillCategoryCode, SkillLevel } from "../../api/types";
import { Dialog } from "../../ui/Menu";
import { useToast } from "../../ui/Toast";

export const LEVELS: SkillLevel[] = ["NOT_ACQUIRED", "PROMPTED", "ACQUIRED"];
export const levelLabel: Record<SkillLevel, string> = { NOT_ACQUIRED: "Не освоен", PROMPTED: "С подсказкой", ACQUIRED: "Освоен" };
const levelRank: Record<SkillLevel, number> = { NOT_ACQUIRED: 0, PROMPTED: 1, ACQUIRED: 2 };
export const levelClass = (level?: SkillLevel) => level === "ACQUIRED" ? "lvl-acquired" : level === "PROMPTED" ? "lvl-prompted" : level === "NOT_ACQUIRED" ? "lvl-none" : "lvl-unknown";
export const categoryClass = (code: SkillCategoryCode) => `cat-${code}`;
export const formatDay = (value?: string) => value ? new Intl.DateTimeFormat("ru-RU", { day: "numeric", month: "long", year: "numeric" }).format(new Date(`${value.slice(0, 10)}T00:00:00`)) : "—";
const monthName = () => new Intl.DateTimeFormat("ru-RU", { month: "long" }).format(new Date());

export function useSkillCatalog() { return useQuery({ queryKey: ["skill-catalog"], queryFn: api.skillCatalog, staleTime: Infinity }); }

/** The colored grid: one row per category, one cell per skill. */
export function SkillMap({ profile, onToggleGoal, goalPending }: { profile: ChildSkillProfile; onToggleGoal: (skillId: string) => void; goalPending: boolean }) {
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const selected = useMemo(() => profile.categories.flatMap((category) => category.skills).find((skill) => skill.id === selectedId), [profile, selectedId]);
  const last = profile.lastAssessment; const previous = profile.previousAssessment;
  return <section className="panel">
    <div className="panel-heading"><div><h2>Карта навыков</h2><p>{last ? `По оценке от ${formatDay(last.assessedOn)}${previous ? ` · сравнение с ${formatDay(previous.assessedOn)}` : ""}` : "Оценки ещё не было. Проведите первую, чтобы увидеть, что ребёнок уже умеет."}</p></div>
      <div className="skill-legend">{LEVELS.map((level) => <span key={level}><i className={levelClass(level)} />{levelLabel[level]}</span>)}<span><i className="lvl-unknown" />Не оценён</span><span><i className="lvl-unknown" style={{ boxShadow: "inset 0 0 0 2px #d98a0b" }} />Цель</span></div></div>
    {profile.categories.map((category) => <SkillCategoryRow key={category.code} category={category} selectedId={selectedId} onSelect={(id) => setSelectedId((current) => current === id ? null : id)} />)}
    {selected && <SkillDetail skill={selected} onToggleGoal={() => onToggleGoal(selected.id)} pending={goalPending} />}
  </section>;
}

function SkillCategoryRow({ category, selectedId, onSelect }: { category: ChildSkillCategory; selectedId: string | null; onSelect: (id: string) => void }) {
  return <div className="skill-category">
    <div className="skill-category-name"><span className={`skill-letter ${categoryClass(category.code)}`}>{category.letter}</span><div><strong>{category.name}</strong><small>освоено {category.acquired} из {category.total}{category.acquiredDelta > 0 && <> · <span className="skill-delta">+{category.acquiredDelta}</span></>}</small></div></div>
    <div className="skill-cells">{category.skills.map((skill) => {
      const up = skill.level && skill.previousLevel && levelRank[skill.level] > levelRank[skill.previousLevel];
      return <button type="button" key={skill.id} title={`${skill.code} · ${skill.title}${skill.level ? ` — ${levelLabel[skill.level].toLowerCase()}` : ""}`} aria-pressed={selectedId === skill.id}
        className={`skill-cell ${levelClass(skill.level)} ${skill.isGoal ? "goal" : ""} ${up ? "up" : ""} ${selectedId === skill.id ? "selected" : ""}`} onClick={() => onSelect(skill.id)}>{skill.code}</button>;
    })}</div>
  </div>;
}

function SkillDetail({ skill, onToggleGoal, pending }: { skill: ChildSkill; onToggleGoal: () => void; pending: boolean }) {
  const practice = skill.practice;
  return <div className="skill-detail"><div className="panel-heading" style={{ marginBottom: 0 }}><div><strong>{skill.code} · {skill.title}</strong>
    <p>{skill.level ? `${levelLabel[skill.level]} · оценка от ${formatDay(skill.assessedOn)}` : "Ещё не оценивался"}{skill.previousLevel && skill.level !== skill.previousLevel ? ` (было: ${levelLabel[skill.previousLevel].toLowerCase()})` : ""}</p>
    <p>{practice && practice.attempts > 0 ? `На занятиях за 30 дней: ${practice.correct} верно из ${practice.attempts}` : "За последние 30 дней на занятиях не отрабатывался"}</p></div>
    <button type="button" className="secondary-button" disabled={pending} onClick={onToggleGoal}>{skill.isGoal ? "Убрать из целей" : "Сделать целью"}</button></div></div>;
}

export function GoalsPanel({ profile, onEdit }: { profile: ChildSkillProfile; onEdit: () => void }) {
  const active = profile.goals.filter((goal) => goal.status === "ACTIVE");
  const recent = profile.goals.filter((goal) => goal.status === "ACHIEVED").slice(0, 3);
  const practice = new Map(profile.categories.flatMap((category) => category.skills).map((skill) => [skill.id, skill.practice]));
  return <section className="panel"><div className="panel-heading"><h2>Цели на {monthName()}</h2><button type="button" className="text-button" onClick={onEdit}>Изменить</button></div>
    {active.length ? <div className="goal-list">{active.map((goal) => { const p = practice.get(goal.skillId); return <div className="goal-row" key={goal.id}><strong>{goal.code}</strong><span>{goal.title}<small>{p && p.attempts ? `${p.correct} из ${p.attempts} верно за 30 дней` : "ещё не отрабатывалась"}</small></span></div>; })}</div>
      : <p className="muted">Целей пока нет. Выберите 3–5 навыков, над которыми работаете в этом месяце.</p>}
    {recent.length > 0 && <><p className="section-title" style={{ marginTop: ".4rem" }}>Достигнуто</p><div className="goal-list">{recent.map((goal) => <div className="goal-row" key={goal.id}><strong style={{ background: "#e4f1e6", color: "#2e6a52" }}>✓</strong><span>{goal.code} · {goal.title}</span></div>)}</div></>}
  </section>;
}

export function GoalsDialog({ childId, profile, onClose }: { childId: string; profile: ChildSkillProfile; onClose: () => void }) {
  const toast = useToast(); const cache = useQueryClient();
  const [selected, setSelected] = useState<string[]>(profile.goals.filter((goal) => goal.status === "ACTIVE").map((goal) => goal.skillId));
  const save = useMutation({ mutationFn: () => api.replaceSkillGoals(childId, selected), onSuccess: () => { void cache.invalidateQueries({ queryKey: ["child-skills", childId] }); toast.show("Цели сохранены"); onClose(); }, onError: (error) => toast.show(messageForError(error), "error") });
  const toggle = (id: string) => setSelected((current) => current.includes(id) ? current.filter((item) => item !== id) : current.length >= 10 ? current : [...current, id]);
  return <Dialog title="Цели" onClose={onClose} className="modal-wide">
    <p className="muted">Выбрано {selected.length} из 10. Цель закроется сама, когда навык отметят освоенным.</p>
    <div className="skill-picker">{profile.categories.map((category) => <fieldset key={category.code}><legend>{category.letter} · {category.name}</legend>{category.skills.map((skill) => <label key={skill.id}><input type="checkbox" checked={selected.includes(skill.id)} disabled={!selected.includes(skill.id) && selected.length >= 10} onChange={() => toggle(skill.id)} /><span className={`skill-tag ${levelClass(skill.level)}`}>{skill.code}</span>{skill.title}</label>)}</fieldset>)}</div>
    <div className="dialog-actions end"><button type="button" className="secondary-button" onClick={onClose}>Отмена</button><button type="button" className="primary-button" disabled={save.isPending} onClick={() => save.mutate()}>{save.isPending ? "Сохраняем…" : "Сохранить"}</button></div>
  </Dialog>;
}

const today = () => { const now = new Date(); return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`; };

/** A new assessment starts from the current map, so the specialist only changes what moved. */
export function AssessmentDialog({ childId, profile, onClose }: { childId: string; profile: ChildSkillProfile; onClose: () => void }) {
  const toast = useToast(); const cache = useQueryClient();
  const specialists = useQuery({ queryKey: ["specialists", "ACTIVE", ""], queryFn: () => api.listSpecialists({ status: "ACTIVE" }) });
  const [levels, setLevels] = useState<Record<string, SkillLevel | undefined>>(() => Object.fromEntries(profile.categories.flatMap((category) => category.skills).map((skill) => [skill.id, skill.level])));
  const [assessedOn, setAssessedOn] = useState(today()); const [specialistId, setSpecialistId] = useState(profile.lastAssessment?.specialistId ?? ""); const [note, setNote] = useState("");
  const [category, setCategory] = useState<SkillCategoryCode>(profile.categories[0]?.code ?? "ACADEMIC_READINESS");
  const scores = Object.entries(levels).filter((entry): entry is [string, SkillLevel] => entry[1] !== undefined).map(([skillId, level]) => ({ skillId, level }));
  const save = useMutation({
    mutationFn: () => api.createSkillAssessment(childId, { assessedOn, specialistId: specialistId || undefined, note: note.trim() || undefined, scores }),
    onSuccess: () => { void cache.invalidateQueries({ queryKey: ["child-skills", childId] }); void cache.invalidateQueries({ queryKey: ["skill-assessments", childId] }); toast.show("Оценка сохранена"); onClose(); },
    onError: (error) => toast.show(messageForError(error), "error"),
  });
  const current = profile.categories.find((item) => item.code === category);
  return <Dialog title="Оценка навыков" onClose={onClose} className="modal-wide-xl">
    <div className="form-grid" style={{ gridTemplateColumns: "1fr 1fr" }}><label className="field"><span>Дата</span><input type="date" value={assessedOn} max={today()} onChange={(event) => setAssessedOn(event.target.value)} /></label>
      <label className="field"><span>Специалист</span><select value={specialistId} onChange={(event) => setSpecialistId(event.target.value)}><option value="">Не указан</option>{specialists.data?.map((item) => <option key={item.id} value={item.id}>{[item.firstName, item.lastName].filter(Boolean).join(" ")}</option>)}</select></label></div>
    <div className="filter-row" style={{ marginTop: "1rem" }}>{profile.categories.map((item) => { const done = item.skills.filter((skill) => levels[skill.id]).length; return <button type="button" key={item.code} className={category === item.code ? "filter active" : "filter"} onClick={() => setCategory(item.code)}>{item.letter} · {item.name} <small>{done}/{item.total}</small></button>; })}</div>
    <div className="assessment-grid"><div>{current?.skills.map((skill) => <div className="assessment-row" key={skill.id}><strong>{skill.code}</strong><span>{skill.title}</span>
      <div className="level-switch" role="radiogroup" aria-label={skill.title}>{LEVELS.map((level, index) => <button type="button" role="radio" aria-checked={levels[skill.id] === level} key={level} className={`l${index} ${levels[skill.id] === level ? "on" : ""}`} onClick={() => setLevels((value) => ({ ...value, [skill.id]: value[skill.id] === level ? undefined : level }))}>{levelLabel[level]}</button>)}</div></div>)}</div></div>
    <label className="field"><span>Комментарий</span><textarea rows={2} maxLength={1000} value={note} onChange={(event) => setNote(event.target.value)} placeholder="Необязательно" /></label>
    <div className="dialog-actions end"><span className="muted" style={{ marginRight: "auto" }}>Оценено навыков: {scores.length}</span><button type="button" className="secondary-button" onClick={onClose}>Отмена</button><button type="button" className="primary-button" disabled={save.isPending || !scores.length || !assessedOn} onClick={() => save.mutate()}>{save.isPending ? "Сохраняем…" : "Сохранить оценку"}</button></div>
  </Dialog>;
}

/** Small colored skill codes for exercise lists. */
export function SkillTags({ skillIds, catalog, limit = 3 }: { skillIds: string[]; catalog?: SkillCategory[]; limit?: number }) {
  const byId = useMemo(() => new Map((catalog ?? []).flatMap((category) => category.skills).map((skill) => [skill.id, skill])), [catalog]);
  const skills = skillIds.map((id) => byId.get(id)).filter((skill) => skill !== undefined);
  if (!skills.length) return <span className="muted">—</span>;
  return <span className="skill-tags">{skills.slice(0, limit).map((skill) => <span key={skill.id} className={`skill-tag ${categoryClass(skill.category)}`} title={skill.title}>{skill.code} {skill.title}</span>)}{skills.length > limit && <span className="skill-tag lvl-none">+{skills.length - limit}</span>}</span>;
}
