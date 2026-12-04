import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { useForm } from "react-hook-form";
import { Link, useNavigate, useParams } from "react-router-dom";
import { z } from "zod";
import { api, messageForError } from "../../api/client";
import type { ActivationCode, Device, DeviceRole } from "../../api/types";
import { ActionMenu, ConfirmDialog, Dialog, type MenuItem } from "../../ui/Menu";
import { useToast } from "../../ui/Toast";
import { Failure, PageLoading } from "../dashboard/DashboardPage";
import { DeviceStatusBadge, formatDate, roleName } from "./DeviceBits";

type Filter = "ALL" | "CHILD" | "SPECIALIST";
const filterLabels: Record<Filter, string> = { ALL: "Все", CHILD: "Детские", SPECIALIST: "Специалиста" };
const STALE_MS = 3 * 24 * 60 * 60 * 1000;
type ConnectDefaults = { deviceName: string; deviceRole: DeviceRole };

export function DevicesPage() {
  const toast = useToast(); const cache = useQueryClient();
  const [filter, setFilter] = useState<Filter>("ALL"); const [search, setSearch] = useState(""); const [connect, setConnect] = useState<ConnectDefaults | null>(null);
  const [renaming, setRenaming] = useState<Device | null>(null); const [deleting, setDeleting] = useState<Device | null>(null);
  const devices = useQuery({ queryKey: ["devices"], queryFn: () => api.listDevices(), refetchInterval: 30_000 });
  const all = devices.data ?? [];
  const matches = (device: Device) => device.name.toLocaleLowerCase().includes(search.trim().toLocaleLowerCase()) && (filter === "ALL" || filter === device.role);
  const connected = all.filter((device) => device.status === "ACTIVE" && matches(device));
  const inactive = all.filter((device) => device.status !== "ACTIVE" && matches(device));
  const activeCount = all.filter((device) => device.status === "ACTIVE").length; const onlineCount = all.filter((device) => device.status === "ACTIVE" && device.isOnline).length;
  const stale = all.find((device) => device.status === "ACTIVE" && !device.isOnline && device.lastSeenAt && Date.now() - Date.parse(device.lastSeenAt) > STALE_MS);
  const update = useMutation({ mutationFn: (input: { device: Device; status: "ACTIVE" | "BLOCKED" }) => api.updateDevice(input.device.id, { status: input.status }), onSuccess: (device) => { void cache.invalidateQueries({ queryKey: ["devices"] }); toast.show(device.status === "BLOCKED" ? "Планшет заблокирован" : "Планшет разблокирован"); }, onError: (error) => toast.show(messageForError(error), "error") });
  const remove = useMutation({ mutationFn: (device: Device) => api.deleteDevice(device.id), onSuccess: (_, device) => { void cache.invalidateQueries({ queryKey: ["devices"] }); toast.show(`«${device.name}» удалён из списка`); setDeleting(null); }, onError: (error) => toast.show(messageForError(error), "error") });
  const menuFor = (device: Device): MenuItem[] => [
    ...(device.status === "UNLINKED" ? [{ label: "Подключить снова", onSelect: () => setConnect({ deviceName: device.name, deviceRole: device.role }) }] : []),
    ...(device.status === "BLOCKED" ? [{ label: "Разблокировать", onSelect: () => update.mutate({ device, status: "ACTIVE" }) }] : []),
    { label: "Переименовать", onSelect: () => setRenaming(device) },
    "divider",
    { label: "Удалить из списка", danger: true, onSelect: () => setDeleting(device) },
  ];
  return <><div className="page-heading"><div><p className="eyebrow">Устройства</p><h1>Планшеты</h1><p className="muted">{activeCount ? `${activeCount} подключено · ${onlineCount} онлайн` : "Подключайте и проверяйте планшеты центра."}</p></div><button className="primary-button" onClick={() => setConnect({ deviceName: "", deviceRole: "CHILD" })}>Подключить планшет</button></div>
    {stale && <div className="notice"><span>«{stale.name}» не выходил на связь {Math.floor((Date.now() - Date.parse(stale.lastSeenAt!)) / 86_400_000)} дн. Возможно, он выключен или удалено приложение.</span><Link to={`/devices/${stale.id}`}>Посмотреть</Link></div>}
    {devices.isLoading ? <PageLoading /> : devices.isError ? <Failure message={messageForError(devices.error)} onRetry={() => void devices.refetch()} /> : !all.length
      ? <section className="panel"><div className="empty-state"><strong>Планшеты ещё не подключены</strong><p>Создайте код подключения и введите его в приложении Oyla на планшете.</p><button className="primary-button" onClick={() => setConnect({ deviceName: "", deviceRole: "CHILD" })}>Подключить планшет</button></div></section>
      : <><div className="toolbar"><div className="filter-row">{(Object.keys(filterLabels) as Filter[]).map((item) => <button key={item} className={filter === item ? "filter active" : "filter"} onClick={() => setFilter(item)}>{filterLabels[item]}</button>)}</div><label className="search"><span className="sr-only">Поиск устройства</span><input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Поиск по названию" /></label></div>
        <p className="section-title">Подключённые</p>
        {connected.length ? <div className="device-grid">{connected.map((device) => <Link key={device.id} to={`/devices/${device.id}`} className="device-card"><header><div><strong>{device.name}</strong></div><span className={`role-chip ${device.role === "CHILD" ? "child" : "specialist"}`}>{device.role === "CHILD" ? "Детский" : "Специалиста"}</span></header><div><DeviceStatusBadge device={device} /> <small>{device.isOnline ? "" : formatDate(device.lastSeenAt)}</small></div><small>{[device.model, device.androidVersion && `Android ${device.androidVersion}`, device.appVersion && `v${device.appVersion}`].filter(Boolean).join(" · ") || "—"}</small></Link>)}</div> : <div className="empty-inline">{search || filter !== "ALL" ? "Ничего не найдено" : "Нет подключённых планшетов"}</div>}
        {inactive.length > 0 && <><p className="section-title">Отвязанные и заблокированные · {inactive.length}</p><div className="device-list">{inactive.map((device) => <div className="device-list-row" key={device.id}><div><strong>{device.name}</strong><small>{roleName(device.role)} · последний раз {formatDate(device.lastSeenAt)}</small></div><div><DeviceStatusBadge device={device} /><ActionMenu label={`Действия: ${device.name}`} items={menuFor(device)} /></div></div>)}</div></>}</>}
    {connect && <ConnectDeviceDialog defaults={connect} onClose={() => setConnect(null)} onConnected={() => { void devices.refetch(); setConnect(null); }} />}
    {renaming && <RenameDeviceDialog device={renaming} onClose={() => setRenaming(null)} />}
    {deleting && <ConfirmDialog title="Удалить из списка?" text={`«${deleting.name}» пропадёт из списка. Подключить его снова можно новым кодом.`} pending={remove.isPending} onConfirm={() => remove.mutate(deleting)} onClose={() => setDeleting(null)} />}
  </>;
}

function RenameDeviceDialog({ device, onClose }: { device: Device; onClose: () => void }) {
  const toast = useToast(); const cache = useQueryClient(); const [name, setName] = useState(device.name);
  const save = useMutation({ mutationFn: () => api.updateDevice(device.id, { name: name.trim() }), onSuccess: (result) => { void cache.invalidateQueries({ queryKey: ["devices"] }); cache.setQueryData(["device", result.id], result); toast.show("Название сохранено"); onClose(); }, onError: (error) => toast.show(messageForError(error), "error") });
  return <Dialog title="Переименовать" onClose={onClose}><form className="form-stack" onSubmit={(event) => { event.preventDefault(); save.mutate(); }}><label className="field"><span>Название</span><input autoFocus value={name} onChange={(event) => setName(event.target.value)} minLength={2} maxLength={160} /></label><div className="dialog-actions end"><button type="button" className="secondary-button" onClick={onClose}>Отмена</button><button className="primary-button" disabled={name.trim().length < 2 || save.isPending}>Сохранить</button></div></form></Dialog>;
}

const activationSchema = z.object({ deviceName: z.string().trim().min(2, "Укажите название устройства").max(160), deviceRole: z.enum(["CHILD", "SPECIALIST"]) });
type ActivationForm = z.infer<typeof activationSchema>;

function ConnectDeviceDialog({ defaults, onClose, onConnected }: { defaults: ConnectDefaults; onClose: () => void; onConnected: () => void }) {
  const toast = useToast(); const [activation, setActivation] = useState<ActivationCode | null>(null); const [startedAt, setStartedAt] = useState(0); const [now, setNow] = useState(Date.now()); const [connected, setConnected] = useState<Device | null>(null);
  const devices = useQuery({ queryKey: ["activation-device-poll", activation?.id], queryFn: () => api.listDevices(), enabled: Boolean(activation && !connected && Date.parse(activation.expiresAt) > now), refetchInterval: activation && !connected && Date.parse(activation.expiresAt) > now ? 3_000 : false });
  const form = useForm<ActivationForm>({ resolver: zodResolver(activationSchema), defaultValues: defaults });
  const create = useMutation({ mutationFn: api.createActivationCode, onSuccess: (code) => { setStartedAt(Date.now()); setActivation(code); setNow(Date.now()); }, onError: (error) => toast.show(messageForError(error), "error") });
  useEffect(() => { if (!activation || connected) return; const id = window.setInterval(() => setNow(Date.now()), 1_000); return () => window.clearInterval(id); }, [activation, connected]);
  useEffect(() => {
    if (!activation || !devices.data || connected) return;
    const newDevice = devices.data.find((device) => device.name === activation.deviceName && device.role === activation.deviceRole && device.status === "ACTIVE" && Date.parse(device.activatedAt ?? "") >= startedAt - 5_000);
    if (newDevice) { setConnected(newDevice); void devices.refetch(); }
  }, [activation, connected, devices, startedAt]);
  const expired = activation ? Date.parse(activation.expiresAt) <= now : false;
  const remaining = activation ? Math.max(0, Math.ceil((Date.parse(activation.expiresAt) - now) / 1_000)) : 0;
  const close = () => { if (activation && !connected && !expired) void api.cancelActivationCode(activation.id); onClose(); };
  if (connected) return <Dialog title="Планшет подключён" onClose={onClose}><div className="success-state"><div className="success-mark">✓</div><strong>{connected.name}</strong><p>Устройство появилось в списке и получило доступ центра.</p><Link className="primary-button" to={`/devices/${connected.id}`} onClick={onConnected}>Открыть карточку устройства</Link><button className="text-button" onClick={onConnected}>Закрыть</button></div></Dialog>;
  if (activation) return <Dialog title="Введите код на планшете" onClose={close}><div className="activation-code-state"><p className="code-display">{activation.activationCode}</p><p className={expired ? "timer expired" : "timer"}>{expired ? "Срок кода истёк" : `Действует ещё ${formatCountdown(remaining)}`}</p><ol><li>Откройте Oyla на планшете.</li><li>Введите этот код.</li><li>Дождитесь подтверждения подключения.</li></ol>{devices.isError && <p className="inline-error">Не удаётся проверить подключение. Код остаётся действительным, попробуйте позже.</p>}<div className="dialog-actions"><button className="secondary-button" onClick={() => { if (!navigator.clipboard) { toast.show("Копирование недоступно в этом браузере", "error"); return; } void navigator.clipboard.writeText(activation.activationCode).then(() => toast.show("Код скопирован")).catch(() => toast.show("Не удалось скопировать код", "error")); }}>Скопировать код</button>{expired ? <button className="primary-button" onClick={() => { setActivation(null); setConnected(null); form.reset(defaults); }}>Создать новый код</button> : <button className="text-button" onClick={close}>Отменить</button>}</div></div></Dialog>;
  return <Dialog title="Подключить планшет" onClose={onClose}><p className="muted">Сначала задайте понятное название и роль планшета.</p><form className="form-stack" onSubmit={form.handleSubmit((value) => create.mutate(value))} noValidate><label className="field"><span>Название устройства</span><input autoFocus placeholder="Детский планшет — Кабинет 1" {...form.register("deviceName")} />{form.formState.errors.deviceName?.message && <small className="field-error">{form.formState.errors.deviceName.message}</small>}</label><label className="field"><span>Роль</span><select {...form.register("deviceRole")}><option value="CHILD">Детский планшет</option><option value="SPECIALIST">Планшет специалиста</option></select></label><div className="dialog-actions"><button className="primary-button" disabled={create.isPending}>{create.isPending ? "Создаём…" : "Получить код"}</button><button type="button" className="text-button" onClick={onClose}>Отмена</button></div></form></Dialog>;
}

function formatCountdown(seconds: number) { const minutes = Math.floor(seconds / 60); return `${minutes}:${String(seconds % 60).padStart(2, "0")}`; }

const deviceEditSchema = z.object({ name: z.string().trim().min(2, "Укажите название устройства").max(160), role: z.enum(["CHILD", "SPECIALIST"]) });
type DeviceEdit = z.infer<typeof deviceEditSchema>;

export function DeviceDetailsPage() {
  const { deviceId = "" } = useParams(); const navigate = useNavigate(); const toast = useToast(); const queryClient = useQueryClient(); const deviceQuery = useQuery({ queryKey: ["device", deviceId], queryFn: () => api.getDevice(deviceId) });
  const edit = useForm<DeviceEdit>({ resolver: zodResolver(deviceEditSchema) });
  useEffect(() => { if (deviceQuery.data) edit.reset({ name: deviceQuery.data.name, role: deviceQuery.data.role }); }, [deviceQuery.data, edit]);
  const invalidate = () => void queryClient.invalidateQueries({ queryKey: ["devices"] });
  const mutation = useMutation({ mutationFn: (input: { name?: string; role?: DeviceRole; status?: "ACTIVE" | "BLOCKED" }) => api.updateDevice(deviceId, input), onSuccess: (device) => { queryClient.setQueryData(["device", deviceId], device); invalidate(); toast.show("Изменения сохранены"); }, onError: (error) => toast.show(messageForError(error), "error") });
  const [deleting, setDeleting] = useState(false);
  const remove = useMutation({ mutationFn: () => api.deleteDevice(deviceId), onSuccess: () => { invalidate(); toast.show("Планшет удалён из списка"); navigate("/devices", { replace: true }); }, onError: (error) => toast.show(messageForError(error), "error") });
  const unlink = useMutation({ mutationFn: () => api.unlinkDevice(deviceId), onSuccess: () => { invalidate(); toast.show("Планшет отвязан"); navigate("/devices", { replace: true }); }, onError: (error) => toast.show(messageForError(error), "error") });
  if (deviceQuery.isLoading) return <PageLoading />;
  if (deviceQuery.isError) return <Failure message={messageForError(deviceQuery.error)} onRetry={() => void deviceQuery.refetch()} />;
  if (!deviceQuery.data) return <Failure message="Устройство не найдено." onRetry={() => void deviceQuery.refetch()} />;
  const device = deviceQuery.data;
  return <><div className="page-heading"><div><Link className="back-link" to="/devices">← Устройства</Link><p className="eyebrow">Карточка устройства</p><h1>{device.name}</h1><p className="muted">{roleName(device.role)}</p></div><DeviceStatusBadge device={device} /></div><div className="detail-grid"><section className="panel"><h2>Данные планшета</h2><dl className="details"><dt>Центр</dt><dd>Текущий центр</dd><dt>Статус</dt><dd><DeviceStatusBadge device={device} /></dd><dt>Device ID</dt><dd className="mono">{device.id}</dd><dt>Модель</dt><dd>{device.model ?? "—"}</dd><dt>Android</dt><dd>{device.androidVersion ?? "—"}</dd><dt>Версия приложения</dt><dd>{device.appVersion ?? "—"}</dd><dt>Активирован</dt><dd>{formatDate(device.activatedAt)}</dd><dt>Последнее подключение</dt><dd>{formatDate(device.lastSeenAt)}</dd></dl></section><section className="panel"><h2>Настройки</h2><form className="form-stack" onSubmit={edit.handleSubmit((data) => mutation.mutate(data))} noValidate><label className="field"><span>Название</span><input {...edit.register("name")} />{edit.formState.errors.name?.message && <small className="field-error">{edit.formState.errors.name.message}</small>}</label><label className="field"><span>Роль</span><select {...edit.register("role")}><option value="CHILD">Детский планшет</option><option value="SPECIALIST">Планшет специалиста</option></select></label><button className="secondary-button" disabled={mutation.isPending}>{mutation.isPending ? "Сохраняем…" : "Сохранить изменения"}</button></form><hr /><div className="danger-zone"><h3>Доступ устройства</h3>{device.status === "BLOCKED" ? <button className="secondary-button" disabled={mutation.isPending} onClick={() => mutation.mutate({ status: "ACTIVE" })}>Разблокировать</button> : <button className="danger-button" disabled={mutation.isPending || device.status === "UNLINKED"} onClick={() => window.confirm("Заблокировать планшет? Он не сможет открыть занятия до разблокировки.") && mutation.mutate({ status: "BLOCKED" })}>Заблокировать</button>}<button className="danger-link" disabled={unlink.isPending || device.status === "UNLINKED"} onClick={() => window.confirm("После отвязки планшет потеряет доступ к центру. Для повторного подключения потребуется новый код активации. Продолжить?") && unlink.mutate()}>Отвязать планшет</button>{device.status !== "ACTIVE" && <button className="danger-link" onClick={() => setDeleting(true)}>Удалить из списка</button>}</div></section></div>
    {deleting && <ConfirmDialog title="Удалить из списка?" text={`«${device.name}» пропадёт из списка. Подключить его снова можно новым кодом.`} pending={remove.isPending} onConfirm={() => remove.mutate()} onClose={() => setDeleting(false)} />}</>;
}
