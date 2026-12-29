import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useMemo, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { api, messageForError } from "../../api/client";
import { activityTypeLabel, isGameActivity, isCenterGenerated, CENTER_GENERATED_TYPES, GRID_MATH_OPS, type GridMathOp, type ActivityType, type ContentExercise, type ContentExerciseOption, type GameExerciseConfig, type LessonTemplate, type WhiteboardColor, type WhiteboardExerciseConfig, type SkillCategory, type SkillCategoryCode, type ExerciseSkills } from "../../api/types";
import { Failure, PageLoading } from "../dashboard/DashboardPage";
import { useAuth } from "../../auth/AuthContext";
import { Dialog } from "../../ui/Menu";
import { SkillPicker, SkillTags, categoryClass, useSkillCatalog } from "../skills/SkillBits";

const canEdit = (role?: string | null) => role === "OWNER" || role === "ADMIN" || role === "METHODIST";
type DraftOption = { id?: string; label: string; imageAssetId?: string; imageUrl?: string; isCorrect: boolean };
const activityLabel = (type?: ActivityType) => activityTypeLabel(type);
const palette: WhiteboardColor[] = ["BLACK", "BLUE", "GREEN", "RED", "ORANGE", "PURPLE"];

export function ExercisesPage() {
  const [scope, setScope] = useState<"ALL" | "SYSTEM" | "CENTER">("ALL"); const [status, setStatus] = useState<"ALL" | "ACTIVE" | "ARCHIVED">("ACTIVE"); const [search, setSearch] = useState(""); const [category, setCategory] = useState<SkillCategoryCode | "ALL">("ALL"); const [type, setType] = useState<ActivityType | "">("");
  const exercises = useQuery({ queryKey: ["content-exercises", scope, status], queryFn: () => api.listExercises({ ownership: scope === "ALL" ? undefined : scope, status: status === "ALL" ? undefined : status }) });
  const catalog = useSkillCatalog(); const links = useQuery({ queryKey: ["exercise-skill-links"], queryFn: api.exerciseSkillLinks });
  const skillsOf = useMemo(() => new Map((links.data ?? []).map((link) => [link.exerciseId, link.skillIds])), [links.data]);
  const skillById = useMemo(() => new Map((catalog.data ?? []).flatMap((item) => item.skills).map((skill) => [skill.id, skill])), [catalog.data]);
  const inCategory = (exercise: ContentExercise, code: SkillCategoryCode) => (skillsOf.get(exercise.id) ?? []).some((id) => skillById.get(id)?.category === code);
  if (exercises.isLoading) return <PageLoading />; if (exercises.error) return <Failure message={messageForError(exercises.error)} onRetry={() => void exercises.refetch()} />;
  const all = exercises.data ?? [];
  const query = search.trim().toLocaleLowerCase();
  /** Search also finds exercises by the skills they train: «Л4» or «цвет». */
  const matches = (exercise: ContentExercise) => !query || exercise.title.toLocaleLowerCase().includes(query) || exercise.instructionText.toLocaleLowerCase().includes(query)
    || (skillsOf.get(exercise.id) ?? []).some((id) => { const skill = skillById.get(id); return skill && (skill.code.toLocaleLowerCase() === query || skill.title.toLocaleLowerCase().includes(query)); });
  const visible = all.filter((exercise) => (category === "ALL" || inCategory(exercise, category)) && (!type || exercise.activityType === type) && matches(exercise));
  const types = [...new Set(all.map((exercise) => exercise.activityType))];
  const categoryName = category === "ALL" ? "все навыки" : catalog.data?.find((item) => item.code === category)?.name.toLocaleLowerCase();
  return <><div className="page-heading"><div><h1>Упражнения</h1><p className="muted">{all.length} {all.length % 10 === 1 && all.length % 100 !== 11 ? "упражнение" : [2, 3, 4].includes(all.length % 10) && ![12, 13, 14].includes(all.length % 100) ? "упражнения" : "упражнений"} · каждое привязано к навыкам ABLLS</p></div><Link className="primary-button" to="/content/exercises/new">Создать упражнение</Link></div>
    {catalog.data && <div className="category-tiles"><button type="button" className={`category-tile ${category === "ALL" ? "active" : ""}`} onClick={() => setCategory("ALL")}><span className="skill-letter lvl-none">∑</span><strong>Все навыки</strong><small>{all.length} упр.</small></button>{catalog.data.map((item) => <button type="button" key={item.code} className={`category-tile ${category === item.code ? "active" : ""}`} onClick={() => setCategory(item.code)}><span className={`skill-letter ${categoryClass(item.code)}`}>{item.letter}</span><strong>{item.name}</strong><small>{all.filter((exercise) => inCategory(exercise, item.code)).length} упр.</small></button>)}</div>}
    <div className="exercise-filters"><label className="search"><span className="sr-only">Поиск упражнений</span><input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Название или навык, например Л4" /></label>
      <select aria-label="Тип игры" value={type} onChange={(event) => setType(event.target.value as ActivityType | "")}><option value="">Тип игры: все</option>{types.map((value) => <option key={value} value={value}>{activityLabel(value)}</option>)}</select>
      <select aria-label="Источник" value={scope} onChange={(event) => setScope(event.target.value as typeof scope)}><option value="ALL">Источник: все</option><option value="SYSTEM">Библиотека Oyla</option><option value="CENTER">Нашего центра</option></select>
      <select aria-label="Статус" value={status} onChange={(event) => setStatus(event.target.value as typeof status)}><option value="ACTIVE">Активные</option><option value="ARCHIVED">Архив</option><option value="ALL">Все статусы</option></select>
      <span className="count">Показано: {categoryName} · {visible.length}</span></div>
    {visible.length ? <div className="exercise-grid">{visible.map((exercise) => <Link key={exercise.id} className="exercise-card" to={`/content/exercises/${exercise.id}`}>
      <header><span>{activityLabel(exercise.activityType)}</span>{exercise.ownership === "CENTER" && <span>Наше</span>}{exercise.status === "ARCHIVED" && <span>Архив</span>}{exercise.templateUsageCount > 0 && <span>в {exercise.templateUsageCount} шабл.</span>}</header>
      <div><strong>{exercise.title}</strong>{exercise.instructionText && <p>{exercise.instructionText}</p>}</div>
      <SkillTags skillIds={skillsOf.get(exercise.id) ?? []} catalog={catalog.data} limit={3} /></Link>)}</div>
      : <div className="panel empty-state"><strong>Ничего не найдено</strong><p>Попробуйте другой навык или сбросьте фильтры.</p></div>}</>;
}

/** Which skills an exercise trains. Oyla exercises are tagged by Oyla; a centre retags its own copies. */
function ExerciseSkillsPanel({ exercise }: { exercise: ContentExercise }) {
  const { role } = useAuth(); const cache = useQueryClient(); const catalog = useSkillCatalog(); const [editing, setEditing] = useState(false);
  const links = useQuery({ queryKey: ["exercise-skills", exercise.id], queryFn: () => api.exerciseSkills(exercise.id) });
  const editable = exercise.ownership === "CENTER" && canEdit(role);
  return <section className="panel narrow" style={{ marginBottom: "1rem" }}><div className="panel-heading"><div><h2>Развивает навыки</h2><p>{exercise.ownership === "SYSTEM" ? "Навыки упражнений Oyla задаёт Oyla. В копии их можно изменить." : "По этим навыкам упражнение подбирается под цели ребёнка."}</p></div>{editable && <button type="button" className="text-button" onClick={() => setEditing(true)}>Изменить</button>}</div>
    {links.data ? <SkillTags skillIds={links.data.skillIds} catalog={catalog.data} limit={8} /> : <p className="muted">Загружаем…</p>}
    {editing && links.data && catalog.data && <ExerciseSkillsDialog exerciseId={exercise.id} initial={links.data.skillIds} catalog={catalog.data} onClose={() => setEditing(false)} onSaved={(result) => { cache.setQueryData(["exercise-skills", exercise.id], result); void cache.invalidateQueries({ queryKey: ["exercise-skill-links"] }); setEditing(false); }} />}
  </section>;
}

function ExerciseSkillsDialog({ exerciseId, initial, catalog, onClose, onSaved }: { exerciseId: string; initial: string[]; catalog: SkillCategory[]; onClose: () => void; onSaved: (result: ExerciseSkills) => void }) {
  const [selected, setSelected] = useState(initial);
  const save = useMutation({ mutationFn: () => api.replaceExerciseSkills(exerciseId, selected), onSuccess: onSaved });
  return <Dialog title="Навыки упражнения" onClose={onClose} className="modal-wide"><p className="muted">Выбрано {selected.length} из 8.</p>
    <SkillPicker categories={catalog} selected={selected} max={8} onChange={setSelected} />
    {save.error && <p className="form-error">{messageForError(save.error)}</p>}
    <div className="dialog-actions end"><button type="button" className="secondary-button" onClick={onClose}>Отмена</button><button type="button" className="primary-button" disabled={save.isPending} onClick={() => save.mutate()}>{save.isPending ? "Сохраняем…" : "Сохранить"}</button></div></Dialog>;
}

export function ExerciseEditorPage() {
  const { exerciseId = "new" } = useParams(); const isNew = exerciseId === "new"; const navigate = useNavigate(); const cache = useQueryClient();
  const existing = useQuery({ queryKey: ["content-exercise", exerciseId], queryFn: () => api.getExercise(exerciseId), enabled: !isNew });
  const [title, setTitle] = useState(""); const [instruction, setInstruction] = useState(""); const [activityType, setActivityType] = useState<ActivityType>("SINGLE_CHOICE"); const [audioAssetId, setAudioAssetId] = useState<string | undefined>(); const [options, setOptions] = useState<DraftOption[]>(defaultOptions()); const [whiteboard, setWhiteboard] = useState<WhiteboardExerciseConfig>(defaultWhiteboard()); const [uploading, setUploading] = useState<number | "audio" | "background" | null>(null);
  const [level, setLevel] = useState(1); const [mathOp, setMathOp] = useState<GridMathOp>("+");
  useEffect(() => { if (existing.data) { setTitle(existing.data.title); setInstruction(existing.data.instructionText); setActivityType(existing.data.activityType); setAudioAssetId(existing.data.instructionAudioAssetId); setOptions(existing.data.options.map(toDraft)); if (existing.data.whiteboardConfig) setWhiteboard(existing.data.whiteboardConfig); if (existing.data.gameConfig?.level) setLevel(existing.data.gameConfig.level); if (existing.data.gameConfig?.mathOp) setMathOp(existing.data.gameConfig.mathOp as GridMathOp); } }, [existing.data]);
  // Generated games carry no cards: only the level (and the GRID_MATH operator) is stored, the server draws a variant per lesson.
  // A copy of an Oyla game may have its own letters, word or sound: the editor keeps them.
  const kept = existing.data?.gameConfig;
  const gameConfig = isCenterGenerated(activityType) ? { ...(kept && { groupLabels: kept.groupLabels, word: kept.word, operandA: kept.operandA, sound: kept.sound, imageAssetKey: kept.imageAssetKey }), generate: true, level, mathOp: activityType === "GRID_MATH" ? mathOp : undefined } : undefined;
  // The standard text of a letter or syllable game is offered until the methodist writes their own.
  const changeType = (type: ActivityType) => { setActivityType(type); setInstruction(current => !current || STANDARD_INSTRUCTION_TEXTS.includes(current) ? STANDARD_INSTRUCTIONS[type] ?? "" : current); };
  const save = useMutation({ mutationFn: () => isNew ? api.createExercise({ title, instructionText: instruction, activityType, instructionAudioAssetId: audioAssetId, options: activityType === "SINGLE_CHOICE" ? options : undefined, whiteboardConfig: activityType === "WHITEBOARD" ? whiteboard : undefined, gameConfig }) : api.updateExercise(exerciseId, { title, instructionText: instruction, instructionAudioAssetId: audioAssetId, options: activityType === "SINGLE_CHOICE" ? options : undefined, whiteboardConfig: activityType === "WHITEBOARD" ? whiteboard : undefined, gameConfig }), onSuccess: result => { cache.invalidateQueries({ queryKey: ["content-exercises"] }); cache.setQueryData(["content-exercise", result.id], result); navigate(`/content/exercises/${result.id}`); } });
  const archive = useMutation({ mutationFn: () => existing.data?.status === "ACTIVE" ? api.archiveExercise(exerciseId) : api.restoreExercise(exerciseId), onSuccess: result => { cache.setQueryData(["content-exercise", exerciseId], result); cache.invalidateQueries({ queryKey: ["content-exercises"] }); } });
  const duplicate = useMutation({ mutationFn: () => api.duplicateExercise(exerciseId), onSuccess: result => { cache.invalidateQueries({ queryKey: ["content-exercises"] }); navigate(`/content/exercises/${result.id}`); } });
  if (!isNew && existing.isLoading) return <PageLoading />; if (existing.error) return <Failure message={messageForError(existing.error)} onRetry={() => void existing.refetch()} />;
  const readOnly = !isNew && existing.data?.ownership === "SYSTEM";
  const upload = async (index: number | "audio" | "background", file?: File) => { if (!file) return; setUploading(index); try { const asset = await api.uploadMedia(index === "audio" ? "audio" : "images", file); if (index === "audio") setAudioAssetId(asset.id); else if (index === "background") setWhiteboard(current => ({ ...current, backgroundAssetId: asset.id, backgroundUrl: asset.url })); else setOptions(current => current.map((option, i) => i === index ? { ...option, imageAssetId: asset.id, imageUrl: asset.url } : option)); } catch (error) { window.alert(messageForError(error)); } finally { setUploading(null); } };
  const setCorrect = (index: number) => setOptions(current => current.map((option, i) => ({ ...option, isCorrect: i === index })));
  return <><Link className="back-link" to="/content/exercises">← К упражнениям</Link><div className="page-heading"><div><p className="eyebrow">Контент · {activityLabel(activityType)}</p><h1>{isNew ? "Новое упражнение" : readOnly ? existing.data?.title : "Редактор упражнения"}</h1><p className="muted">{activityType === "WHITEBOARD" ? "Совместная доска без автоматической проверки ответа." : isCenterGenerated(activityType) && !readOnly ? "Игра Oyla: картинки, числа и порядок подбираются заново для каждого занятия. Выберите уровень сложности." : isGameActivity(activityType) ? "Игровое упражнение Oyla. Его состав настраивается в библиотеке Oyla; здесь можно добавить его в шаблон занятия." : "От 2 до 6 вариантов и ровно один правильный ответ."}</p></div>{readOnly && <button className="primary-button" onClick={() => duplicate.mutate()}>Создать копию</button>}</div>
    {!isNew && existing.data && <ExerciseSkillsPanel exercise={existing.data} />}
    <section className="panel narrow"><div className="form-grid">{isNew && <label className="field"><span>Тип упражнения</span><select value={activityType} onChange={event => changeType(event.target.value as ActivityType)}><option value="SINGLE_CHOICE">Выбор картинки</option><option value="WHITEBOARD">Белая доска</option><optgroup label="Игры: вариант составляется автоматически">{CENTER_GENERATED_TYPES.map(type => <option key={type} value={type}>{activityTypeLabel(type)}</option>)}</optgroup></select></label>}<label className="field"><span>Название</span><input disabled={readOnly} value={title} onChange={event => setTitle(event.target.value)} /></label><label className="field"><span>Инструкция</span><textarea disabled={readOnly} value={instruction} onChange={event => setInstruction(event.target.value)} rows={3} /></label><label className="field"><span>Аудио инструкции (необязательно)</span>{audioAssetId ? <span className="inline-note">Аудио загружено · <button className="text-button" disabled={readOnly} onClick={() => setAudioAssetId(undefined)}>убрать</button></span> : <input disabled={readOnly || uploading === "audio"} type="file" accept="audio/mpeg,audio/mp4,audio/aac,audio/ogg,audio/wav" onChange={event => void upload("audio", event.target.files?.[0])} />}</label></div>
      {activityType === "SINGLE_CHOICE" ? <><h2>Варианты ответа</h2><div className="content-options">{options.map((option, index) => <div className="content-option" key={option.id ?? index}><strong>{index + 1}.</strong><div className="option-image">{option.imageUrl ? <PrivateMediaImage url={option.imageUrl} alt={option.label || "Вариант"} /> : <span>Нет изображения</span>}<input disabled={readOnly || uploading === index} type="file" accept="image/jpeg,image/png,image/webp" onChange={event => void upload(index,event.target.files?.[0])} /></div><label className="field"><span>Название</span><input disabled={readOnly} value={option.label} onChange={event => setOptions(current => current.map((item, i) => i === index ? { ...item, label: event.target.value } : item))} /></label><label className="correct-choice"><input disabled={readOnly} type="radio" checked={option.isCorrect} onChange={() => setCorrect(index)} /> Правильный</label>{!readOnly && options.length > 2 && <button className="text-button danger-text" onClick={() => setOptions(current => current.filter((_, i) => i !== index))}>Удалить</button>}</div>)}</div>{!readOnly && options.length < 6 && <button className="secondary-button" onClick={() => setOptions(current => [...current, { label: "", isCorrect: false }])}>+ Добавить вариант</button>}</> : activityType === "WHITEBOARD" ? <WhiteboardEditor config={whiteboard} readOnly={readOnly} uploading={uploading} onUpload={file => void upload("background", file)} onChange={setWhiteboard} /> : isCenterGenerated(activityType) && !readOnly ? <GeneratedGameEditor kept={kept} type={activityType} level={level} mathOp={mathOp} onLevel={setLevel} onMathOp={setMathOp} /> : <GameExercisePreview exercise={existing.data} />}
      {!readOnly && <div className="dialog-actions"><button className="primary-button" disabled={save.isPending || uploading !== null} onClick={() => save.mutate()}>{save.isPending ? "Сохраняем…" : "Сохранить"}</button><Link className="secondary-button" to="/content/exercises">Отмена</Link>{!isNew && <button className="text-button danger-text" disabled={archive.isPending} onClick={() => archive.mutate()}>{existing.data?.status === "ACTIVE" ? "Архивировать" : "Восстановить"}</button>}</div>}{save.error && <p className="form-error">{messageForError(save.error)}</p>}{archive.error && <p className="form-error">{messageForError(archive.error)}</p>}</section></>;
}

export function TemplatesPage() {
  const [scope, setScope] = useState<"ALL" | "SYSTEM" | "CENTER">("ALL"); const [status,setStatus]=useState<"ALL"|"ACTIVE"|"ARCHIVED">("ACTIVE"); const [search,setSearch]=useState("");
  const templates=useQuery({queryKey:["lesson-templates",scope,status,search],queryFn:()=>api.listTemplates({ownership:scope==="ALL"?undefined:scope,status:status==="ALL"?undefined:status,search})});
  if(templates.isLoading)return <PageLoading/>;if(templates.error)return <Failure message={messageForError(templates.error)} onRetry={()=>void templates.refetch()}/>;
  return <><div className="page-heading"><div><h1>Шаблоны занятий</h1><p className="muted">Готовые последовательности упражнений для запуска на планшете.</p></div><Link className="primary-button" to="/content/templates/new">+ Создать шаблон</Link></div><section className="panel"><div className="toolbar"><div className="filter-row">{(["ALL","SYSTEM","CENTER"] as const).map(value=><button key={value} className={`filter ${scope===value?"active":""}`} onClick={()=>setScope(value)}>{value==="ALL"?"Все":value==="SYSTEM"?"Oyla":"Центра"}</button>)}{(["ACTIVE","ARCHIVED","ALL"]as const).map(value=><button key={value} className={`filter ${status===value?"active":""}`} onClick={()=>setStatus(value)}>{value==="ALL"?"Все статусы":value==="ACTIVE"?"Активные":"Архив"}</button>)}</div><label className="search"><input value={search} onChange={event=>setSearch(event.target.value)} placeholder="Поиск шаблонов"/></label></div><div className="template-grid">{templates.data?.map(template=><TemplateCard key={template.id} template={template}/>)}</div>{!templates.data?.length&&<div className="empty-state"><p>Шаблонов по этим фильтрам пока нет.</p></div>}</section></>;
}

function TemplateCard({template}:{template:LessonTemplate}) { return <Link className="template-card" to={`/content/templates/${template.id}`}><div><strong>{template.name}</strong><p>{template.description || "Без описания"}</p></div><span>{template.exerciseCount} упражнений · {template.ownership === "SYSTEM" ? "Oyla" : "Центр"}</span><span className="status-badge muted-badge">{template.status === "ACTIVE" ? "Активен" : "Архив"}</span></Link>; }

export function TemplateEditorPage() {
  const { templateId="new" }=useParams();const isNew=templateId==="new";const navigate=useNavigate();const cache=useQueryClient();const current=useQuery({queryKey:["lesson-template",templateId],queryFn:()=>api.getTemplate(templateId),enabled:!isNew});const library=useQuery({queryKey:["template-library"],queryFn:()=>api.listExercises({status:"ACTIVE"})});
  const [name,setName]=useState("");const [description,setDescription]=useState("");const [items,setItems]=useState<string[]>([]);const [search,setSearch]=useState("");
  useEffect(()=>{if(current.data){setName(current.data.name);setDescription(current.data.description||"");setItems(current.data.items.sort((a,b)=>a.position-b.position).map(item=>item.exerciseId));}},[current.data]);
  const save=useMutation({mutationFn:()=>isNew?api.createTemplate({name,description:description||undefined,items:items.map(exerciseId=>({exerciseId}))}):api.updateTemplate(templateId,{name,description:description||undefined,items:items.map(exerciseId=>({exerciseId}))}),onSuccess:result=>{cache.invalidateQueries({queryKey:["lesson-templates"]});navigate(`/content/templates/${result.id}`);}});const duplicate=useMutation({mutationFn:()=>api.duplicateTemplate(templateId),onSuccess:result=>{cache.invalidateQueries({queryKey:["lesson-templates"]});navigate(`/content/templates/${result.id}`);}});const archive=useMutation({mutationFn:()=>current.data?.status==="ACTIVE"?api.archiveTemplate(templateId):api.restoreTemplate(templateId),onSuccess:result=>cache.setQueryData(["lesson-template",templateId],result)});
  if(!isNew&&current.isLoading)return <PageLoading/>;if(current.error)return <Failure message={messageForError(current.error)} onRetry={()=>void current.refetch()}/>;const readOnly=!isNew&&current.data?.ownership==="SYSTEM";const visible=(library.data||[]).filter(exercise=>`${exercise.title} ${exercise.instructionText}`.toLowerCase().includes(search.toLowerCase()));const move=(index:number,delta:number)=>setItems(currentItems=>{const next=[...currentItems];const target=index+delta;if(target<0||target>=next.length)return next;[next[index],next[target]]=[next[target],next[index]];return next;});
  return <><Link className="back-link" to="/content/templates">← К шаблонам</Link><div className="page-heading"><div><h1>{isNew?"Новый шаблон":readOnly?current.data?.name:"Конструктор занятия"}</h1><p className="muted">Состав сохраняется атомарно и станет snapshot при запуске занятия.</p></div>{readOnly&&<button className="primary-button" onClick={()=>duplicate.mutate()}>Создать копию</button>}</div><section className="panel"><div className="form-grid"><label className="field"><span>Название</span><input disabled={readOnly} value={name} onChange={event=>setName(event.target.value)}/></label><label className="field"><span>Описание</span><textarea disabled={readOnly} value={description} onChange={event=>setDescription(event.target.value)} rows={2}/></label></div><div className="template-builder"><div><h2>Библиотека упражнений</h2><label className="search"><input value={search} onChange={event=>setSearch(event.target.value)} placeholder="Поиск"/></label><div className="builder-list">{visible.map(exercise=><button key={exercise.id} disabled={readOnly||items.length>=30} className="builder-item" onClick={()=>setItems(currentItems=>[...currentItems,exercise.id])}><span>{exercise.title}</span><small>{activityLabel(exercise.activityType)} · {exercise.ownership==="SYSTEM"?"Oyla":"Центр"}</small></button>)}</div></div><div><h2>Состав занятия · {items.length}</h2><div className="builder-list">{items.map((id,index)=>{const exercise=library.data?.find(candidate=>candidate.id===id);return <div className="builder-item static" key={`${id}-${index}`}><span>{index+1}. {exercise?.title||"Упражнение"}</span><small>{activityLabel(exercise?.activityType)}</small>{!readOnly&&<div><button className="text-button" onClick={()=>move(index,-1)}>↑</button><button className="text-button" onClick={()=>move(index,1)}>↓</button><button className="text-button danger-text" onClick={()=>setItems(currentItems=>currentItems.filter((_,i)=>i!==index))}>×</button></div>}</div>})}{!items.length&&<p className="muted">Добавьте хотя бы одно упражнение.</p>}</div></div></div>{!readOnly&&<div className="dialog-actions"><button className="primary-button" disabled={save.isPending||!items.length} onClick={()=>save.mutate()}>{save.isPending?"Сохраняем…":"Сохранить"}</button><Link className="secondary-button" to="/content/templates">Отмена</Link>{!isNew&&<button className="text-button danger-text" onClick={()=>archive.mutate()}>{current.data?.status==="ACTIVE"?"Архивировать":"Восстановить"}</button>}</div>}{save.error&&<p className="form-error">{messageForError(save.error)}</p>}</section></>;
}

function defaultOptions(): DraftOption[] { return Array.from({length:4},()=>({label:"",isCorrect:false})).map((option,index)=>({...option,isCorrect:index===0})); }
function defaultWhiteboard(): WhiteboardExerciseConfig { return { childDrawingInitiallyEnabled: true, availableColors: ["BLACK", "BLUE", "GREEN", "RED"], defaultColor: "BLACK", defaultBrushSize: "MEDIUM", allowEraser: true, allowClear: true }; }
function toDraft(option:ContentExerciseOption):DraftOption { return {id:option.id,label:option.label||"",imageAssetId:option.imageAssetId,imageUrl:option.imageUrl,isCorrect:option.isCorrect}; }

function WhiteboardEditor({ config, readOnly, uploading, onUpload, onChange }: { config: WhiteboardExerciseConfig; readOnly: boolean; uploading: number | "audio" | "background" | null; onUpload: (file?: File) => void; onChange: (value: WhiteboardExerciseConfig) => void }) {
  const toggleColor = (color: WhiteboardColor) => { const next = config.availableColors.includes(color) ? config.availableColors.filter(item => item !== color) : [...config.availableColors, color]; if (!next.length || next.length > 6) return; onChange({ ...config, availableColors: next, defaultColor: next.includes(config.defaultColor) ? config.defaultColor : next[0] }); };
  return <><h2>Настройки белой доски</h2><div className="form-grid"><label className="field"><span>Фон</span>{config.backgroundUrl ? <><PrivateMediaImage url={config.backgroundUrl} alt="Фон доски" /><button className="text-button" disabled={readOnly} onClick={() => onChange({ ...config, backgroundAssetId: undefined, backgroundUrl: undefined })}>Без фона</button></> : <input disabled={readOnly || uploading === "background"} type="file" accept="image/jpeg,image/png,image/webp" onChange={event => onUpload(event.target.files?.[0])} />}</label><label className="correct-choice"><input disabled={readOnly} type="checkbox" checked={config.childDrawingInitiallyEnabled} onChange={event => onChange({ ...config, childDrawingInitiallyEnabled: event.target.checked })} /> Ребёнок может рисовать сразу</label><label className="field"><span>Основной цвет</span><select disabled={readOnly} value={config.defaultColor} onChange={event => onChange({ ...config, defaultColor: event.target.value as WhiteboardColor })}>{config.availableColors.map(color => <option key={color}>{color}</option>)}</select></label><label className="field"><span>Толщина кисти</span><select disabled={readOnly} value={config.defaultBrushSize} onChange={event => onChange({ ...config, defaultBrushSize: event.target.value as WhiteboardExerciseConfig["defaultBrushSize"] })}><option value="THIN">Тонкая</option><option value="MEDIUM">Средняя</option><option value="THICK">Толстая</option></select></label><label className="correct-choice"><input disabled={readOnly} type="checkbox" checked={config.allowEraser} onChange={event => onChange({ ...config, allowEraser: event.target.checked })} /> Ластик</label><label className="correct-choice"><input disabled={readOnly} type="checkbox" checked={config.allowClear} onChange={event => onChange({ ...config, allowClear: event.target.checked })} /> Очистка для специалиста</label></div><div className="filter-row">{palette.map(color => <button key={color} disabled={readOnly} className={`filter ${config.availableColors.includes(color) ? "active" : ""}`} onClick={() => toggleColor(color)}>{color}</button>)}</div><div className="option-image whiteboard-preview">{config.backgroundUrl ? <PrivateMediaImage url={config.backgroundUrl} alt="Предпросмотр доски" /> : <span>Пустая доска</span>}<span>Предпросмотр рабочей области</span></div></>;
}

/** Read-only view of game exercises: the web editor does not author these types yet. */
const LEVEL_LABELS: Record<number, string> = { 1: "лёгкий", 2: "средний", 3: "сложный" };
const CATEGORY_LABELS: Record<string, string> = { fruit: "Фрукты", vegetable: "Овощи", food: "Еда", animal: "Животные", transport: "Транспорт", thing: "Вещи", nature: "Природа" };

const isLetterGame = (type: ActivityType) => STANDARD_INSTRUCTIONS[type] !== undefined;
/** What a letter or syllable game always keeps, whatever its level (docs/game-generation-contract.md, section 6). */
function letterFacts(type: ActivityType, config: GameExerciseConfig): string[] {
  return [
    config.groupLabels?.length ? `Буквы: ${config.groupLabels.join(", ")}` : undefined,
    config.word ? `Слово: ${config.word}` : undefined,
    config.sound ? `Буква в слове: ${config.sound}` : undefined,
    type === "SAY_WORD" && config.operandA ? `Слогов: ${config.operandA}` : undefined,
    type === "INSERT_LETTER" && config.word && config.operandA !== undefined ? `Пропущена буква: ${config.word[config.operandA]}` : undefined,
    type === "FIRST_SOUND" && config.imageAssetKey ? "Картинка всегда одна и та же" : undefined,
  ].filter((fact): fact is string => fact !== undefined);
}

/** Generated games have no fixed cards: the server draws a new variant for every lesson. */
function GeneratedGameNote({ type, config }: { type: ActivityType; config: GameExerciseConfig }) {
  const facts = [
    `Уровень: ${LEVEL_LABELS[config.level ?? 1] ?? config.level}`,
    config.category ? `Тема: ${CATEGORY_LABELS[config.category] ?? config.category}` : undefined,
    config.mathOp ? `Действие: ${config.mathOp === "±" ? "плюс и минус" : config.mathOp === "-" ? "−" : config.mathOp}` : undefined,
    config.sound && !isLetterGame(type) ? `Звук: ${config.sound}` : undefined,
    config.groupLabels?.length && !isLetterGame(type) ? `Группы: ${config.groupLabels.join(" и ")}` : undefined,
    ...(isLetterGame(type) ? letterFacts(type, config) : []),
  ].filter(Boolean);
  return <><p className="muted">Каждое занятие получает новый случайный вариант: картинки, числа и порядок подбираются автоматически.</p><ul>{facts.map(fact => <li key={fact}>{fact}</li>)}</ul></>;
}

/** Standard texts; the server makes those of FIND_WORDS and SAY_WORD exact for every variant («…с мягким знаком»). */
const STANDARD_INSTRUCTIONS: Partial<Record<ActivityType, string>> = {
  FIRST_SOUND: "С какого звука начинается слово?",
  INSERT_LETTER: "Какая буква пропущена?",
  SPLIT_CHOICE: "Найди, где слово разделено на слоги правильно",
  SPLIT_WORD: "Раздели слово на слоги: нажимай между буквами",
  FIND_WORDS: "Найди все слова с этой буквой",
  SORT_LETTERS: "Разложи слова по корзинам: смотри на выделенную букву",
  SAY_WORD: "Придумай слово и скажи его вслух",
  TOWERS: "Поставь столько кубиков, сколько показывает цифра",
};
const STANDARD_INSTRUCTION_TEXTS = Object.values(STANDARD_INSTRUCTIONS);

/** What each level of the centre-created generated games gives the child (docs/game-generation-contract.md, sections 5 and 6). */
const GENERATED_LEVEL_HINTS: Partial<Record<ActivityType, [string, string, string]>> = {
  HEIGHTS: ["3 ребёнка, рост заметно различается", "4–5 детей, рост может отличаться на одно деление", "6 детей, рост может отличаться на одно деление"],
  CLOCK: ["Целые часы", "Четверти часа: 00, 15, 30 и 45 минут", "Каждые 5 минут, варианты похожи на правильный"],
  SEQUENCE: ["3 дела из разных частей дня, время не показывается", "4 дела, время на карточках", "5 дел, бывают близкие по времени"],
  DIRECTIONS: ["4 машины: вверх, вниз, влево, вправо", "6 машин: добавляются две диагонали", "9 машин: все 8 направлений и одно повторное"],
  GRID_MATH: ["Поле 3×3, по 2–3 закрашенные клетки", "Поле 3×3, в первом узоре 3–5 клеток", "Поле 4×4, в первом узоре 4–7 клеток"],
  FIRST_SOUND: ["2 буквы, которые звучат совсем по-разному", "2 похожие буквы: Б–П, В–Ф, Г–К, Д–Т, Ж–Ш, З–Ц", "4 буквы, две из них похожи"],
  INSERT_LETTER: ["Выбор из Е и Ё", "Выбор из Ь и Ъ", "Выбор из Ь, Ъ, Е и Ё"],
  SPLIT_CHOICE: ["Слова из 2 слогов", "Слова из 3 слогов", "Слова из 2 и 3 слогов вперемешку"],
  SPLIT_WORD: ["Слова из 2 слогов", "Слова из 3 слогов", "Слова из 3 и 4 слогов"],
  FIND_WORDS: ["6 слов, из них 3 с Ь или с Ъ", "8 слов, из них 4 нужных", "9 слов, из них 4 нужных"],
  SORT_LETTERS: ["Е и Ё, 4 слова", "Ь и Ъ, 6 слов", "Ь, Ъ, Е и Ё, 8 слов"],
  SAY_WORD: ["Слово из 2 слогов", "Слово из 3 слогов", "Слово с Ь или Ъ"],
  TOWERS: ["Тарелки с цифрами 1, 2, 3 по порядку", "Тарелки с цифрами от 1 до 5 по порядку", "5 разных чисел от 1 до 10 вперемешку"],
};

/** Level (and GRID_MATH operator) of a generated game created by the centre. */
function GeneratedGameEditor({ type, level, mathOp, kept, onLevel, onMathOp }: { type: ActivityType; level: number; mathOp: GridMathOp; kept?: GameExerciseConfig; onLevel: (value: number) => void; onMathOp: (value: GridMathOp) => void }) {
  const fixed = kept && isLetterGame(type) ? letterFacts(type, kept) : [];
  return <><h2>{activityTypeLabel(type)}</h2><div className="form-grid">
    <label className="field"><span>Уровень сложности</span><select value={level} onChange={event => onLevel(Number(event.target.value))}>{[1, 2, 3].map(value => <option key={value} value={value}>{value} — {LEVEL_LABELS[value]}</option>)}</select></label>
    {type === "GRID_MATH" && <label className="field"><span>Действие</span><select value={mathOp} onChange={event => onMathOp(event.target.value as GridMathOp)}>{GRID_MATH_OPS.map(op => <option key={op.value} value={op.value}>{op.label}</option>)}</select></label>}
  </div>{fixed.length > 0 ? <ul>{fixed.map(fact => <li key={fact}>{fact}</li>)}</ul> : <p className="muted">{GENERATED_LEVEL_HINTS[type]?.[level - 1]}</p>}<p className="muted">Каждое занятие получает новый случайный вариант.</p></>;
}

function GameExercisePreview({ exercise }: { exercise?: ContentExercise }) {
  if (!exercise) return null;
  const config = exercise.gameConfig;
  const options = [...exercise.options].sort((a, b) => a.sortOrder - b.sortOrder);
  const groupLabel = (key?: string) => key === "A" ? config?.groupLabels?.[0] ?? "A" : key === "B" ? config?.groupLabels?.[1] ?? "B" : undefined;
  const mazeLabels: Record<string, string> = { wave: "Волна", zigzag: "Зигзаг", spiral: "Спираль" };
  if (config?.generate) return <><h2>{activityTypeLabel(exercise.activityType)}</h2><GeneratedGameNote type={exercise.activityType} config={config} /></>;
  return <><h2>{activityTypeLabel(exercise.activityType)}</h2>
    {exercise.activityType === "MAZE" && <p className="muted">Форма дорожки: {mazeLabels[config?.mazeLayout ?? ""] ?? config?.mazeLayout ?? "—"}</p>}
    {exercise.activityType === "REMEMBER" && <p className="muted">Картинка показывается {((config?.showTargetMs ?? 3000) / 1000).toLocaleString("ru-RU")} с</p>}
    {exercise.activityType === "WORD_BUILD" && <p className="muted">Слово: {options.filter(option => option.sequenceIndex).sort((a, b) => (a.sequenceIndex ?? 0) - (b.sequenceIndex ?? 0)).map(option => option.label).join("")}</p>}
    {options.length > 0 && <div className="table-wrap"><table><thead><tr><th>#</th><th>Карточка</th><th>Роль</th></tr></thead><tbody>{options.map((option, index) => <tr key={option.id}><td>{index + 1}</td><td>{option.label || option.localImageAssetKey || "Изображение"}</td><td>{exercise.activityType === "SORT" ? `Группа «${groupLabel(option.groupKey) ?? "—"}»` : exercise.activityType === "WORD_BUILD" ? (option.sequenceIndex ? `Буква ${option.sequenceIndex}` : "Лишняя буква") : option.isCorrect ? (exercise.activityType === "REMEMBER" ? "Запомнить" : exercise.activityType === "ODD_ONE" ? "Лишнее" : "Правильный") : "—"}</td></tr>)}</tbody></table></div>}</>;
}

function PrivateMediaImage({ url, alt }: { url: string; alt: string }) {
  const [objectUrl, setObjectUrl] = useState<string>();
  useEffect(() => { let active = true; let current: string | undefined; void api.mediaBlob(url).then(blob => { if (active) { current = URL.createObjectURL(blob); setObjectUrl(current); } }).catch(() => undefined); return () => { active = false; if (current) URL.revokeObjectURL(current); }; }, [url]);
  return objectUrl ? <img src={objectUrl} alt={alt} /> : <span>Загрузка…</span>;
}
