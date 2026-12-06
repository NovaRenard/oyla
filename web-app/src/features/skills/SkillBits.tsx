import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useMemo, useState } from "react";
import { api, messageForError } from "../../api/client";
import type { ChildSkill, ChildSkillCategory, ChildSkillProfile, SkillCategory, SkillCategoryCode, SkillTablet } from "../../api/types";
import { Dialog } from "../../ui/Menu";
import { useToast } from "../../ui/Toast";

/** The centre's ABLLS scale: 0 — cannot do it yet … 4 — fully masters it. */
export const SCORES = [0, 1, 2, 3, 4];
export const scoreLabel: Record<number, string> = { 0: "не выполняет", 1: "начальный уровень", 2: "с помощью", 3: "почти самостоятельно", 4: "освоен" };
/** Colour step of a score on its own scale (a skill may top out below 4). */
export const scoreClass = (score?: number, max = 4) => score === undefined ? "lvl-unknown" : `lvl-s${Math.round((Math.min(score, max) * 4) / max)}`;
export const categoryClass = (code: SkillCategoryCode) => `cat-${code}`;
export const tabletLabel: Record<SkillTablet, string> = { FULL: "отрабатывается на планшете", PARTIAL: "частично на планшете", NONE: "вне планшета" };
export const formatDay = (value?: string) => value ? new Intl.DateTimeFormat("ru-RU", { day: "numeric", month: "long", year: "numeric" }).format(new Date(`${value.slice(0, 10)}T00:00:00`)) : "—";
const monthName = () => new Intl.DateTimeFormat("ru-RU", { month: "long" }).format(new Date());
const scoreText = (skill: ChildSkill) => skill.score === undefined ? "не оценён" : `${skill.score} из ${skill.maxScore} — ${scoreLabel[skill.score] ?? ""}`;

export function useSkillCatalog() { return useQuery({ queryKey: ["skill-catalog"], queryFn: api.skillCatalog, staleTime: Infinity }); }

/** Search by CRM number or words of the title. */
const matches = (query: string, skill: { code: string; title: string; subdomain: string }) => {
  const q = query.trim().toLowerCase(); if (!q) return true;
  return skill.code === q || skill.code.startsWith(q) && /^\d+$/.test(q) || `${skill.title} ${skill.subdomain}`.toLowerCase().includes(q);
};
const bySubdomain = <T extends { subdomain: string }>(skills: T[]) => skills.reduce<Array<[string, T[]]>>((groups, skill) => {
  const last = groups[groups.length - 1]; if (last && last[0] === skill.subdomain) last[1].push(skill); else groups.push([skill.subdomain, [skill]]); return groups;
}, []);

/** The ABLLS map of one child: a row per domain, opened into subdomains of numbered cells coloured by score. */
export function SkillMap({ profile, onToggleGoal, goalPending, onSyncCrm, syncPending }: { profile: ChildSkillProfile; onToggleGoal: (skillId: string) => void; goalPending: boolean; onSyncCrm?: () => void; syncPending?: boolean }) {
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [query, setQuery] = useState(""); const [tabletOnly, setTabletOnly] = useState(false);
  const [open, setOpen] = useState<Set<string>>(() => new Set(profile.categories.filter((category) => category.skills.some((skill) => skill.isGoal)).map((category) => category.code)));
  const selected = useMemo(() => profile.categories.flatMap((category) => category.skills).find((skill) => skill.id === selectedId), [profile, selectedId]);
  const filtering = query.trim() !== "" || tabletOnly;
  const visible = (skill: ChildSkill) => matches(query, skill) && (!tabletOnly || skill.tablet !== "NONE");
  const last = profile.lastAssessment; const previous = profile.previousAssessment;
  const toggle = (code: string) => setOpen((current) => { const next = new Set(current); if (next.has(code)) next.delete(code); else next.add(code); return next; });
  return <section className="panel">
    <div className="panel-heading"><div><h2>Карта навыков ABLLS</h2><p>{last ? `По оценке от ${formatDay(last.assessedOn)}${last.source === "CRM" ? " (из CRM)" : ""}${previous ? ` · сравнение с ${formatDay(previous.assessedOn)}` : ""}` : "Оценки ещё не было. Проведите первую или загрузите оценки из CRM."}</p></div>
      {profile.crmLinked && onSyncCrm && <button type="button" className="secondary-button" disabled={syncPending} onClick={onSyncCrm}>{syncPending ? "Загружаем…" : "Обновить из CRM"}</button>}</div>
    <div className="skill-toolbar"><input type="search" placeholder="Номер или название навыка" value={query} onChange={(event) => setQuery(event.target.value)} aria-label="Поиск навыка" />
      <label className="check-inline"><input type="checkbox" checked={tabletOnly} onChange={(event) => setTabletOnly(event.target.checked)} />Только для планшета</label>
      <div className="skill-legend">{SCORES.map((score) => <span key={score} title={scoreLabel[score]}><i className={scoreClass(score)} />{score}</span>)}<span><i className="lvl-unknown" />не оценён</span><span><i className="lvl-unknown" style={{ boxShadow: "inset 0 0 0 2px #d98a0b" }} />цель</span></div></div>
    {profile.categories.map((category) => {
      const skills = category.skills.filter(visible);
      if (filtering && !skills.length) return null;
      return <SkillCategoryRow key={category.code} category={category} skills={skills} open={filtering || open.has(category.code)} onToggle={() => toggle(category.code)} selectedId={selectedId} onSelect={(id) => setSelectedId((current) => current === id ? null : id)} />;
    })}
    {filtering && !profile.categories.some((category) => category.skills.some(visible)) && <p className="muted">Ничего не нашлось.</p>}
    {selected && <SkillDetail skill={selected} onToggleGoal={() => onToggleGoal(selected.id)} pending={goalPending} />}
  </section>;
}

function SkillCategoryRow({ category, skills, open, onToggle, selectedId, onSelect }: { category: ChildSkillCategory; skills: ChildSkill[]; open: boolean; onToggle: () => void; selectedId: string | null; onSelect: (id: string) => void }) {
  const percent = (value: number) => `${category.total ? (value * 100) / category.total : 0}%`;
  return <div className="skill-category">
    <button type="button" className="skill-category-name" aria-expanded={open} onClick={onToggle}><span className={`skill-letter ${categoryClass(category.code)}`}>{category.letter}</span>
      <div><strong>{category.name}</strong><small>оценено {category.scored} из {category.total} · освоено {category.acquired}{category.acquiredDelta > 0 && <> · <span className="skill-delta">+{category.acquiredDelta}</span></>}</small>
        <span className="skill-bar" aria-hidden="true"><i className="lvl-s4" style={{ width: percent(category.acquired) }} /><i className="lvl-s2" style={{ width: percent(category.prompted) }} /><i className="lvl-s0" style={{ width: percent(category.scored - category.acquired - category.prompted) }} /></span></div>
      <span className="chevron">{open ? "▾" : "▸"}</span></button>
    {open && <div className="skill-subdomains">{bySubdomain(skills).map(([subdomain, items]) => <div className="skill-subdomain" key={subdomain}><small>{subdomain}</small>
      <div className="skill-cells">{items.map((skill) => {
        const up = skill.score !== undefined && skill.previousScore !== undefined && skill.score > skill.previousScore;
        return <button type="button" key={skill.id} title={`${skill.code} · ${skill.title} — ${scoreText(skill)}`} aria-pressed={selectedId === skill.id}
          className={`skill-cell ${scoreClass(skill.score, skill.maxScore)} ${skill.isGoal ? "goal" : ""} ${up ? "up" : ""} ${skill.tablet === "NONE" ? "offline" : ""} ${selectedId === skill.id ? "selected" : ""}`} onClick={() => onSelect(skill.id)}>{skill.code}</button>;
      })}</div></div>)}</div>}
  </div>;
}

function SkillDetail({ skill, onToggleGoal, pending }: { skill: ChildSkill; onToggleGoal: () => void; pending: boolean }) {
  const practice = skill.practice;
  return <div className="skill-detail"><div className="panel-heading" style={{ marginBottom: 0 }}><div><strong>{skill.code} · {skill.title}</strong>
    <p>{skill.subdomain} · {tabletLabel[skill.tablet]}</p>
    <p>{skill.score !== undefined ? `Оценка ${scoreText(skill)} · от ${formatDay(skill.assessedOn)}${skill.source === "CRM" ? " (CRM)" : ""}` : "Ещё не оценивался"}{skill.previousScore !== undefined && skill.previousScore !== skill.score ? ` (было: ${skill.previousScore})` : ""}</p>
    <p>{practice && practice.attempts > 0 ? `На занятиях за 30 дней: ${practice.correct} верно из ${practice.attempts}` : "За последние 30 дней на занятиях не отрабатывался"}</p></div>
    <button type="button" className="secondary-button" disabled={pending} onClick={onToggleGoal}>{skill.isGoal ? "Убрать из целей" : "Сделать целью"}</button></div></div>;
}

export function GoalsPanel({ profile, onEdit }: { profile: ChildSkillProfile; onEdit: () => void }) {
  const active = profile.goals.filter((goal) => goal.status === "ACTIVE");
  const recent = profile.goals.filter((goal) => goal.status === "ACHIEVED").slice(0, 3);
  const skills = new Map(profile.categories.flatMap((category) => category.skills).map((skill) => [skill.id, skill]));
  return <section className="panel"><div className="panel-heading"><h2>Цели на {monthName()}</h2><button type="button" className="text-button" onClick={onEdit}>Изменить</button></div>
    {active.length ? <div className="goal-list">{active.map((goal) => { const skill = skills.get(goal.skillId); const p = skill?.practice; return <div className="goal-row" key={goal.id}><strong>{goal.code}</strong><span>{goal.title}<small>{skill?.score !== undefined ? `оценка ${skill.score} из ${skill.maxScore} · ` : ""}{p && p.attempts ? `${p.correct} из ${p.attempts} верно за 30 дней` : "ещё не отрабатывалась"}</small></span></div>; })}</div>
      : <p className="muted">Целей пока нет. Выберите 3–5 навыков, над которыми работаете в этом месяце.</p>}
    {recent.length > 0 && <><p className="section-title" style={{ marginTop: ".4rem" }}>Достигнуто</p><div className="goal-list">{recent.map((goal) => <div className="goal-row" key={goal.id}><strong style={{ background: "#e4f1e6", color: "#2e6a52" }}>✓</strong><span>{goal.code} · {goal.title}</span></div>)}</div></>}
  </section>;
}

interface PickerSkill { id: string; code: string; title: string; subdomain: string; tablet: SkillTablet; score?: number; maxScore: number; }
interface PickerCategory { code: SkillCategoryCode; letter: string; name: string; skills: PickerSkill[]; }
const PickerLimit = 120;

/** Choosing a few skills out of 1451: search, a domain filter, and the chosen ones on top. */
export function SkillPicker({ categories, selected, max, onChange }: { categories: PickerCategory[]; selected: string[]; max: number; onChange: (ids: string[]) => void }) {
  const [query, setQuery] = useState(""); const [domain, setDomain] = useState(""); const [tabletOnly, setTabletOnly] = useState(true);
  const byId = useMemo(() => new Map(categories.flatMap((category) => category.skills).map((skill) => [skill.id, skill])), [categories]);
  const found = categories.filter((category) => !domain || category.code === domain).map((category) => ({ category, skills: category.skills.filter((skill) => matches(query, skill) && (!tabletOnly || skill.tablet !== "NONE")) })).filter((group) => group.skills.length);
  let budget = PickerLimit; const shown = found.map((group) => { const skills = group.skills.slice(0, Math.max(budget, 0)); budget -= skills.length; return { ...group, skills }; }).filter((group) => group.skills.length);
  const total = found.reduce((sum, group) => sum + group.skills.length, 0);
  const toggle = (id: string) => onChange(selected.includes(id) ? selected.filter((item) => item !== id) : selected.length >= max ? selected : [...selected, id]);
  return <div>
    {selected.length > 0 && <div className="skill-tags" style={{ margin: ".6rem 0" }}>{selected.map((id) => { const skill = byId.get(id); return <button type="button" key={id} className="skill-tag chosen" title="Убрать" onClick={() => toggle(id)}>{skill ? `${skill.code} ${skill.title}` : id} ✕</button>; })}</div>}
    <div className="skill-toolbar"><input type="search" placeholder="Номер или название навыка" value={query} onChange={(event) => setQuery(event.target.value)} aria-label="Поиск навыка" />
      <select value={domain} onChange={(event) => setDomain(event.target.value)} aria-label="Раздел"><option value="">Все разделы</option>{categories.map((category) => <option key={category.code} value={category.code}>{category.letter}. {category.name}</option>)}</select>
      <label className="check-inline"><input type="checkbox" checked={tabletOnly} onChange={(event) => setTabletOnly(event.target.checked)} />Только для планшета</label></div>
    <div className="skill-picker">{shown.map(({ category, skills }) => <fieldset key={category.code}><legend>{category.letter} · {category.name}</legend>{skills.map((skill) => <label key={skill.id}><input type="checkbox" checked={selected.includes(skill.id)} disabled={!selected.includes(skill.id) && selected.length >= max} onChange={() => toggle(skill.id)} /><span className={`skill-tag ${scoreClass(skill.score, skill.maxScore)}`}>{skill.code}</span>{skill.title}<small className="muted">{skill.subdomain}</small></label>)}</fieldset>)}
      {!total && <p className="muted">Ничего не нашлось.</p>}{total > PickerLimit && <p className="muted">Показаны первые {PickerLimit} из {total}: уточните поиск или раздел.</p>}</div>
  </div>;
}

export function GoalsDialog({ childId, profile, onClose }: { childId: string; profile: ChildSkillProfile; onClose: () => void }) {
  const toast = useToast(); const cache = useQueryClient();
  const [selected, setSelected] = useState<string[]>(profile.goals.filter((goal) => goal.status === "ACTIVE").map((goal) => goal.skillId));
  const save = useMutation({ mutationFn: () => api.replaceSkillGoals(childId, selected), onSuccess: () => { void cache.invalidateQueries({ queryKey: ["child-skills", childId] }); toast.show("Цели сохранены"); onClose(); }, onError: (error) => toast.show(messageForError(error), "error") });
  return <Dialog title="Цели" onClose={onClose} className="modal-wide">
    <p className="muted">Выбрано {selected.length} из 10. Цель закроется сама, когда навык оценят на 4 из 4.</p>
    <SkillPicker categories={profile.categories} selected={selected} max={10} onChange={setSelected} />
    <div className="dialog-actions end"><button type="button" className="secondary-button" onClick={onClose}>Отмена</button><button type="button" className="primary-button" disabled={save.isPending} onClick={() => save.mutate()}>{save.isPending ? "Сохраняем…" : "Сохранить"}</button></div>
  </Dialog>;
}

const today = () => { const now = new Date(); return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`; };

/** A new assessment starts from the current map; only the scores the specialist changes are saved. */
export function AssessmentDialog({ childId, profile, onClose }: { childId: string; profile: ChildSkillProfile; onClose: () => void }) {
  const toast = useToast(); const cache = useQueryClient();
  const specialists = useQuery({ queryKey: ["specialists", "ACTIVE", ""], queryFn: () => api.listSpecialists({ status: "ACTIVE" }) });
  const initial = useMemo(() => Object.fromEntries(profile.categories.flatMap((category) => category.skills).map((skill) => [skill.id, skill.score])) as Record<string, number | undefined>, [profile]);
  const [scores, setScores] = useState<Record<string, number | undefined>>(initial);
  const [assessedOn, setAssessedOn] = useState(today()); const [specialistId, setSpecialistId] = useState(profile.lastAssessment?.specialistId ?? ""); const [note, setNote] = useState("");
  const [category, setCategory] = useState<SkillCategoryCode>(profile.categories.find((item) => item.skills.some((skill) => skill.isGoal))?.code ?? profile.categories[0]?.code ?? "");
  const [query, setQuery] = useState(""); const [tabletOnly, setTabletOnly] = useState(false);
  const changed = Object.entries(scores).filter((entry): entry is [string, number] => entry[1] !== undefined && entry[1] !== initial[entry[0]]).map(([skillId, score]) => ({ skillId, score }));
  const save = useMutation({
    mutationFn: () => api.createSkillAssessment(childId, { assessedOn, specialistId: specialistId || undefined, note: note.trim() || undefined, scores: changed }),
    onSuccess: () => { void cache.invalidateQueries({ queryKey: ["child-skills", childId] }); void cache.invalidateQueries({ queryKey: ["skill-assessments", childId] }); toast.show("Оценка сохранена"); onClose(); },
    onError: (error) => toast.show(messageForError(error), "error"),
  });
  const searching = query.trim() !== "";
  const rows = profile.categories.filter((item) => searching || item.code === category).flatMap((item) => item.skills).filter((skill) => matches(query, skill) && (!tabletOnly || skill.tablet !== "NONE"));
  return <Dialog title="Оценка навыков ABLLS" onClose={onClose} className="modal-wide-xl">
    <div className="form-grid" style={{ gridTemplateColumns: "1fr 1fr" }}><label className="field"><span>Дата</span><input type="date" value={assessedOn} max={today()} onChange={(event) => setAssessedOn(event.target.value)} /></label>
      <label className="field"><span>Специалист</span><select value={specialistId} onChange={(event) => setSpecialistId(event.target.value)}><option value="">Не указан</option>{specialists.data?.map((item) => <option key={item.id} value={item.id}>{[item.firstName, item.lastName].filter(Boolean).join(" ")}</option>)}</select></label></div>
    <div className="skill-toolbar" style={{ marginTop: "1rem" }}><input type="search" placeholder="Найти навык во всех разделах" value={query} onChange={(event) => setQuery(event.target.value)} aria-label="Поиск навыка" />
      <label className="check-inline"><input type="checkbox" checked={tabletOnly} onChange={(event) => setTabletOnly(event.target.checked)} />Только для планшета</label></div>
    {!searching && <div className="filter-row">{profile.categories.map((item) => { const done = item.skills.filter((skill) => scores[skill.id] !== undefined).length; return <button type="button" key={item.code} className={category === item.code ? "filter active" : "filter"} onClick={() => setCategory(item.code)} title={item.name}>{item.letter}. {item.name} <small>{done}/{item.total}</small></button>; })}</div>}
    <div className="assessment-grid"><div>{bySubdomain(rows).map(([subdomain, items]) => <div key={subdomain}><p className="section-title">{subdomain}</p>{items.map((skill) => <div className="assessment-row" key={skill.id}><strong>{skill.code}</strong><span>{skill.title}</span>
      <div className="level-switch score-switch" role="radiogroup" aria-label={skill.title}>{SCORES.filter((score) => score <= skill.maxScore).map((score) => <button type="button" role="radio" aria-checked={scores[skill.id] === score} key={score} title={scoreLabel[score]} className={`${scoreClass(score, skill.maxScore)} ${scores[skill.id] === score ? "on" : ""}`} onClick={() => setScores((value) => ({ ...value, [skill.id]: value[skill.id] === score ? initial[skill.id] : score }))}>{score}</button>)}</div></div>)}</div>)}
      {!rows.length && <p className="muted">Ничего не нашлось.</p>}</div></div>
    <p className="muted" style={{ fontSize: ".85rem", margin: 0 }}>0 — не выполняет, 1 — начальный уровень, 2 — с помощью, 3 — почти самостоятельно, 4 — освоен.</p>
    <label className="field"><span>Комментарий</span><textarea rows={2} maxLength={1000} value={note} onChange={(event) => setNote(event.target.value)} placeholder="Необязательно" /></label>
    <div className="dialog-actions end"><span className="muted" style={{ marginRight: "auto" }}>Изменено оценок: {changed.length}</span><button type="button" className="secondary-button" onClick={onClose}>Отмена</button><button type="button" className="primary-button" disabled={save.isPending || !changed.length || !assessedOn} onClick={() => save.mutate()}>{save.isPending ? "Сохраняем…" : "Сохранить оценку"}</button></div>
  </Dialog>;
}

/** Small coloured skill numbers for exercise lists. */
export function SkillTags({ skillIds, catalog, limit = 3 }: { skillIds: string[]; catalog?: SkillCategory[]; limit?: number }) {
  const byId = useMemo(() => new Map((catalog ?? []).flatMap((category) => category.skills).map((skill) => [skill.id, skill])), [catalog]);
  const skills = skillIds.map((id) => byId.get(id)).filter((skill) => skill !== undefined);
  if (!skills.length) return <span className="muted">—</span>;
  return <span className="skill-tags">{skills.slice(0, limit).map((skill) => <span key={skill.id} className={`skill-tag ${categoryClass(skill.category)}`} title={`${skill.subdomain}: ${skill.title}`}>{skill.code} {skill.title}</span>)}{skills.length > limit && <span className="skill-tag lvl-s0">+{skills.length - limit}</span>}</span>;
}
