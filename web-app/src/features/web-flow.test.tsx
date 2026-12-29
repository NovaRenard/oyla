import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { BrowserRouter, MemoryRouter, Route, Routes } from "react-router-dom";
import { api, tokenStore } from "../api/client";
import { AuthProvider } from "../auth/AuthContext";
import { ToastProvider } from "../ui/Toast";
import { App } from "../App";
import { DevicesPage, DeviceDetailsPage } from "./devices/DevicesPages";
import { DeviceStatusBadge } from "./devices/DeviceBits";
import { ExerciseEditorPage, TemplateEditorPage } from "./content/ContentPages";
import { CrmIntegrationPage } from "./settings/IntegrationsPages";
import { ChildDetailsPage, ChildrenPage } from "./children/ChildrenPages";

const auth = { user: { id: "u1", email: "owner@example.com", firstName: "Алия", status: "ACTIVE" }, centers: [{ center: { id: "c1", name: "Центр", slug: "center", status: "ACTIVE", timezone: "Asia/Almaty" }, role: "OWNER", status: "ACTIVE" }], activeCenter: { id: "c1", name: "Центр", slug: "center", status: "ACTIVE", timezone: "Asia/Almaty" }, accessToken: "access-token", accessTokenExpiresAt: "2030-01-01T00:00:00Z" };
const device = { id: "d1", name: "Детский планшет — Кабинет 1", role: "CHILD" as const, status: "ACTIVE" as const, isOnline: false, activatedAt: "2026-01-01T00:00:00Z" };
const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
const empty = () => new Response(null, { status: 204 });

function TestProviders({ children }: { children: React.ReactNode }) { return <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ToastProvider><BrowserRouter>{children}</BrowserRouter></ToastProvider></QueryClientProvider>; }

beforeEach(() => { tokenStore.clear(); vi.restoreAllMocks(); });

describe("web device flow", () => {
  it("redirects an unauthenticated user to login", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json({ error: { code: "UNAUTHORIZED", message: "Необходима авторизация" } }, 401)));
    render(<QueryClientProvider client={new QueryClient()}><ToastProvider><AuthProvider><BrowserRouter><App /></BrowserRouter></AuthProvider></ToastProvider></QueryClientProvider>);
    expect(await screen.findByRole("heading", { name: "Войдите в кабинет" })).toBeInTheDocument();
  });

  it("logs in and opens the cabinet", async () => {
    vi.stubGlobal("fetch", vi.fn((input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/refresh")) return Promise.resolve(json({ error: { code: "UNAUTHORIZED", message: "x" } }, 401));
      if (url.includes("/login")) return Promise.resolve(json(auth));
      if (url.includes("/devices") || url.includes("/lessons") || url.includes("/children")) return Promise.resolve(json([]));
      return Promise.resolve(json(auth));
    }));
    render(<QueryClientProvider client={new QueryClient()}><ToastProvider><AuthProvider><BrowserRouter><App /></BrowserRouter></AuthProvider></ToastProvider></QueryClientProvider>);
    await screen.findByRole("heading", { name: "Войдите в кабинет" });
    fireEvent.change(screen.getByLabelText("Email"), { target: { value: "owner@example.com" } });
    fireEvent.change(screen.getByLabelText("Пароль"), { target: { value: "Password123" } });
    fireEvent.click(screen.getByRole("button", { name: "Войти" }));
    expect(await screen.findByRole("heading", { name: /^Добр/ })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Дети/ })).toBeInTheDocument();
  });

  it("shows a safe API error on invalid login", async () => {
    vi.stubGlobal("fetch", vi.fn((input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/refresh")) return Promise.resolve(json({ error: { code: "UNAUTHORIZED", message: "x" } }, 401));
      return Promise.resolve(json({ error: { code: "INVALID_CREDENTIALS", message: "raw backend message" } }, 401));
    }));
    render(<QueryClientProvider client={new QueryClient()}><ToastProvider><AuthProvider><BrowserRouter><App /></BrowserRouter></AuthProvider></ToastProvider></QueryClientProvider>);
    await screen.findByRole("heading", { name: "Войдите в кабинет" });
    fireEvent.change(screen.getByLabelText("Email"), { target: { value: "owner@example.com" } });
    fireEvent.change(screen.getByLabelText("Пароль"), { target: { value: "Password123" } });
    fireEvent.click(screen.getByRole("button", { name: "Войти" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Проверьте email и пароль.");
    expect(screen.queryByText("raw backend message")).not.toBeInTheDocument();
  });

  it("does not show another center's device when API isolates the list", async () => {
    tokenStore.set("access-token");
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json([device])));
    render(<TestProviders><DevicesPage /></TestProviders>);
    expect(await screen.findByText(device.name)).toBeInTheDocument();
    expect(screen.queryByText("Чужой планшет")).not.toBeInTheDocument();
  });

  it("shows an activation code after creation", async () => {
    tokenStore.set("access-token");
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url.includes("activation-codes") && init?.method === "POST") return Promise.resolve(json({ id: "a1", activationCode: "ABCD2345", expiresAt: "2030-01-01T00:10:00Z", deviceName: "Кабинет 1", deviceRole: "CHILD" }));
      return Promise.resolve(json([]));
    });
    vi.stubGlobal("fetch", fetchMock);
    render(<TestProviders><DevicesPage /></TestProviders>);
    await screen.findByText("Планшеты ещё не подключены");
    fireEvent.click(screen.getAllByRole("button", { name: "Подключить планшет" })[0]);
    fireEvent.change(screen.getByLabelText("Название устройства"), { target: { value: "Кабинет 1" } });
    fireEvent.click(screen.getByRole("button", { name: "Получить код" }));
    expect(await screen.findByText("ABCD2345")).toBeInTheDocument();
  });

  it("marks an expired activation code as expired", async () => {
    tokenStore.set("access-token");
    vi.stubGlobal("fetch", vi.fn((input: RequestInfo | URL, init?: RequestInit) => String(input).includes("activation-codes") && init?.method === "POST" ? Promise.resolve(json({ id: "a1", activationCode: "ABCD2345", expiresAt: "2020-01-01T00:00:00Z", deviceName: "Кабинет 1", deviceRole: "CHILD" })) : Promise.resolve(json([]))));
    render(<TestProviders><DevicesPage /></TestProviders>);
    await screen.findByText("Планшеты ещё не подключены"); fireEvent.click(screen.getAllByRole("button", { name: "Подключить планшет" })[0]); fireEvent.change(screen.getByLabelText("Название устройства"), { target: { value: "Кабинет 1" } }); fireEvent.click(screen.getByRole("button", { name: "Получить код" }));
    expect(await screen.findByText("Срок кода истёк")).toBeInTheDocument();
  });

  it("shows success when polling finds the newly activated device", async () => {
    tokenStore.set("access-token");
    let deviceRequests = 0;
    vi.stubGlobal("fetch", vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url.includes("activation-codes") && init?.method === "POST") return Promise.resolve(json({ id: "a1", activationCode: "ABCD2345", expiresAt: "2030-01-01T00:10:00Z", deviceName: "Кабинет 1", deviceRole: "CHILD" }));
      if (url.includes("/devices")) {
        deviceRequests += 1;
        return Promise.resolve(json(deviceRequests >= 2 ? [{ ...device, id: "new-device", name: "Кабинет 1", isOnline: true, activatedAt: new Date().toISOString() }] : []));
      }
      return Promise.resolve(json([]));
    }));
    render(<TestProviders><DevicesPage /></TestProviders>);
    await screen.findByText("Планшеты ещё не подключены"); fireEvent.click(screen.getAllByRole("button", { name: "Подключить планшет" })[0]); fireEvent.change(screen.getByLabelText("Название устройства"), { target: { value: "Кабинет 1" } }); fireEvent.click(screen.getByRole("button", { name: "Получить код" }));
    expect(await screen.findByRole("heading", { name: "Планшет подключён" })).toBeInTheDocument();
  });

  it("renders BLOCKED differently from offline", () => {
    const { rerender } = render(<DeviceStatusBadge device={{ status: "BLOCKED", isOnline: false }} />);
    expect(screen.getByText("Заблокирован")).toBeInTheDocument();
    rerender(<DeviceStatusBadge device={{ status: "ACTIVE", isOnline: false }} />);
    expect(screen.getByText("Офлайн")).toBeInTheDocument();
  });

  it("requires confirmation before unlink", async () => {
    tokenStore.set("access-token");
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(device)));
    const confirm = vi.spyOn(window, "confirm").mockReturnValue(false);
    render(<TestProviders><DeviceDetailsPage /></TestProviders>);
    // The route parameter is empty in this isolated rendering, but the API is still queried and enough for the UI test.
    await screen.findByRole("heading", { name: device.name });
    fireEvent.click(screen.getByRole("button", { name: "Отвязать планшет" }));
    expect(confirm).toHaveBeenCalled();
  });

  it("clears the in-memory session on logout", async () => {
    tokenStore.set("access-token"); vi.stubGlobal("fetch", vi.fn().mockResolvedValue(empty()));
    await api.logout();
    await waitFor(() => expect(tokenStore.get()).toBeNull());
  });
});

describe("WHITEBOARD content flow", () => {
  it("creates a WHITEBOARD definition with its bounded palette and no choice options", async () => {
    tokenStore.set("access-token"); let submitted: unknown;
    vi.stubGlobal("fetch", vi.fn((_: RequestInfo | URL, init?: RequestInit) => {
      submitted = init?.body ? JSON.parse(String(init.body)) : undefined;
      return Promise.resolve(json({ id: "board-1", ownership: "CENTER", activityType: "WHITEBOARD", title: "Дорожка", instructionText: "Проведи линию", status: "ACTIVE", options: [], whiteboardConfig: submitted && (submitted as { whiteboardConfig: unknown }).whiteboardConfig, templateUsageCount: 0, createdAt: "2026-08-09T00:00:00Z", updatedAt: "2026-08-09T00:00:00Z" }, 201));
    }));
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ToastProvider><MemoryRouter initialEntries={["/content/exercises/new"]}><Routes><Route path="/content/exercises/new" element={<ExerciseEditorPage />} /><Route path="/content/exercises/:id" element={<div>Сохранено</div>} /></Routes></MemoryRouter></ToastProvider></QueryClientProvider>);

    fireEvent.change(screen.getByLabelText("Тип упражнения"), { target: { value: "WHITEBOARD" } });
    fireEvent.change(screen.getByLabelText("Название"), { target: { value: "Дорожка" } });
    fireEvent.change(screen.getByLabelText("Инструкция"), { target: { value: "Проведи линию" } });
    expect(screen.getByRole("heading", { name: "Настройки белой доски" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Сохранить" }));

    await waitFor(() => expect(submitted).toMatchObject({ activityType: "WHITEBOARD", whiteboardConfig: { availableColors: ["BLACK", "BLUE", "GREEN", "RED"], defaultColor: "BLACK" } }));
    expect((submitted as { options?: unknown }).options).toBeUndefined();
  });

  it("shows WHITEBOARD alongside SINGLE_CHOICE in the template builder", async () => {
    tokenStore.set("access-token");
    const exercise = (id: string, activityType: "SINGLE_CHOICE" | "WHITEBOARD", title: string) => ({ id, ownership: "CENTER", activityType, title, instructionText: "Инструкция", status: "ACTIVE", options: [], whiteboardConfig: activityType === "WHITEBOARD" ? { childDrawingInitiallyEnabled: true, availableColors: ["BLACK", "BLUE", "GREEN", "RED"], defaultColor: "BLACK", defaultBrushSize: "MEDIUM", allowEraser: true, allowClear: true } : undefined, templateUsageCount: 0, createdAt: "2026-08-09T00:00:00Z", updatedAt: "2026-08-09T00:00:00Z" });
    vi.stubGlobal("fetch", vi.fn(() => Promise.resolve(json([exercise("choice", "SINGLE_CHOICE", "Найди ракету"), exercise("board", "WHITEBOARD", "Нарисуй дорожку")]))));
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ToastProvider><MemoryRouter initialEntries={["/content/templates/new"]}><Routes><Route path="/content/templates/new" element={<TemplateEditorPage />} /></Routes></MemoryRouter></ToastProvider></QueryClientProvider>);

    expect(await screen.findByText("Белая доска · Центр")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Найди ракету/ }));
    fireEvent.click(screen.getByRole("button", { name: /Нарисуй дорожку/ }));
    expect(screen.getByText("1. Найди ракету")).toBeInTheDocument();
    expect(screen.getByText("2. Нарисуй дорожку")).toBeInTheDocument();
  });
});

describe("generated games content flow", () => {
  it("creates «Сложи узоры» with a level and an operator and no options", async () => {
    tokenStore.set("access-token"); let submitted: unknown;
    vi.stubGlobal("fetch", vi.fn((_: RequestInfo | URL, init?: RequestInit) => {
      submitted = init?.body ? JSON.parse(String(init.body)) : undefined;
      return Promise.resolve(json({ id: "grid-1", ownership: "CENTER", activityType: "GRID_MATH", title: "Узоры", instructionText: "Закрась", status: "ACTIVE", options: [], gameConfig: { groupLabels: [], generate: true, level: 2, mathOp: "-" }, templateUsageCount: 0, createdAt: "2026-12-04T00:00:00Z", updatedAt: "2026-12-04T00:00:00Z" }, 201));
    }));
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ToastProvider><MemoryRouter initialEntries={["/content/exercises/new"]}><Routes><Route path="/content/exercises/new" element={<ExerciseEditorPage />} /><Route path="/content/exercises/:id" element={<div>Сохранено</div>} /></Routes></MemoryRouter></ToastProvider></QueryClientProvider>);

    const type = screen.getByLabelText("Тип упражнения");
    for (const name of ["Кто выше?", "Который час?", "По порядку", "Куда едет машина?", "Сложи узоры"]) expect(within(type).getByRole("option", { name })).toBeInTheDocument();
    fireEvent.change(type, { target: { value: "CLOCK" } });
    expect(screen.queryByLabelText("Действие")).not.toBeInTheDocument();
    fireEvent.change(type, { target: { value: "GRID_MATH" } });
    fireEvent.change(screen.getByLabelText("Название"), { target: { value: "Узоры" } });
    fireEvent.change(screen.getByLabelText("Инструкция"), { target: { value: "Закрась" } });
    fireEvent.change(screen.getByLabelText("Уровень сложности"), { target: { value: "2" } });
    fireEvent.change(screen.getByLabelText("Действие"), { target: { value: "-" } });
    expect(screen.getByText("Поле 3×3, в первом узоре 3–5 клеток")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Сохранить" }));

    await waitFor(() => expect(submitted).toMatchObject({ activityType: "GRID_MATH", gameConfig: { generate: true, level: 2, mathOp: "-" } }));
    expect((submitted as { options?: unknown }).options).toBeUndefined();
  });

  it("creates letter and syllable games by level with the standard text", async () => {
    tokenStore.set("access-token"); let submitted: unknown;
    vi.stubGlobal("fetch", vi.fn((_: RequestInfo | URL, init?: RequestInit) => {
      submitted = init?.body ? JSON.parse(String(init.body)) : undefined;
      return Promise.resolve(json({ id: "say-1", ownership: "CENTER", activityType: "SAY_WORD", title: "Слово", instructionText: "Придумай", status: "ACTIVE", options: [], gameConfig: { groupLabels: [], generate: true, level: 3 }, templateUsageCount: 0, createdAt: "2026-12-04T00:00:00Z", updatedAt: "2026-12-04T00:00:00Z" }, 201));
    }));
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ToastProvider><MemoryRouter initialEntries={["/content/exercises/new"]}><Routes><Route path="/content/exercises/new" element={<ExerciseEditorPage />} /><Route path="/content/exercises/:id" element={<div>Сохранено</div>} /></Routes></MemoryRouter></ToastProvider></QueryClientProvider>);

    const type = screen.getByLabelText("Тип упражнения");
    for (const name of ["Первый звук", "Вставь букву", "Где слоги?", "Раздели слово", "Найди слова", "Буквы по корзинам", "Придумай слово"]) expect(within(type).getByRole("option", { name })).toBeInTheDocument();
    fireEvent.change(type, { target: { value: "FIRST_SOUND" } });
    expect(screen.getByLabelText("Инструкция")).toHaveValue("С какого звука начинается слово?");
    expect(screen.getByText("2 буквы, которые звучат совсем по-разному")).toBeInTheDocument();
    fireEvent.change(type, { target: { value: "SAY_WORD" } });
    expect(screen.getByLabelText("Инструкция")).toHaveValue("Придумай слово и скажи его вслух");
    fireEvent.change(screen.getByLabelText("Название"), { target: { value: "Слово" } });
    fireEvent.change(screen.getByLabelText("Уровень сложности"), { target: { value: "3" } });
    expect(screen.getByText("Слово с Ь или Ъ")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Сохранить" }));
    await waitFor(() => expect(submitted).toMatchObject({ activityType: "SAY_WORD", instructionText: "Придумай слово и скажи его вслух", gameConfig: { generate: true, level: 3 } }));
  });

  it("creates a towers game by level and previews the system one", async () => {
    tokenStore.set("access-token"); let submitted: unknown;
    const towers = { id: "t-1", ownership: "CENTER", activityType: "TOWERS", title: "Башенки", instructionText: "Поставь столько кубиков, сколько показывает цифра", status: "ACTIVE", options: [], gameConfig: { groupLabels: [], generate: true, level: 3 }, templateUsageCount: 0, createdAt: "2026-12-29T00:00:00Z", updatedAt: "2026-12-29T00:00:00Z" };
    vi.stubGlobal("fetch", vi.fn((_: RequestInfo | URL, init?: RequestInit) => {
      submitted = init?.body ? JSON.parse(String(init.body)) : undefined;
      return Promise.resolve(json(towers, 201));
    }));
    const { unmount } = render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ToastProvider><MemoryRouter initialEntries={["/content/exercises/new"]}><Routes><Route path="/content/exercises/new" element={<ExerciseEditorPage />} /><Route path="/content/exercises/:id" element={<div>Сохранено</div>} /></Routes></MemoryRouter></ToastProvider></QueryClientProvider>);
    const type = screen.getByLabelText("Тип упражнения");
    expect(within(type).getByRole("option", { name: "Собери башенки" })).toBeInTheDocument();
    fireEvent.change(type, { target: { value: "TOWERS" } });
    expect(screen.getByLabelText("Инструкция")).toHaveValue("Поставь столько кубиков, сколько показывает цифра");
    expect(screen.getByText("Тарелки с цифрами 1, 2, 3 по порядку")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Название"), { target: { value: "Башенки" } });
    fireEvent.change(screen.getByLabelText("Уровень сложности"), { target: { value: "3" } });
    expect(screen.getByText("5 разных чисел от 1 до 10 вперемешку")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Сохранить" }));
    await waitFor(() => expect(submitted).toMatchObject({ activityType: "TOWERS", instructionText: "Поставь столько кубиков, сколько показывает цифра", gameConfig: { generate: true, level: 3 } }));
    unmount();

    // A SYSTEM one opens read-only with its level.
    vi.stubGlobal("fetch", withAuth(url => url.endsWith("/exercises/t-1") ? json({ ...towers, ownership: "SYSTEM" }) : url.endsWith("/exercises/t-1/skills") ? json({ exerciseId: "t-1", skillIds: [] }) : undefined));
    renderAt("/content/exercises/t-1", <Route path="/content/exercises/:exerciseId" element={<ExerciseEditorPage />} />);
    expect(await screen.findByText("Уровень: сложный")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Собери башенки" })).toBeInTheDocument();
  });

  it("keeps the letters of a copied game when its level changes", async () => {
    tokenStore.set("access-token"); let submitted: unknown;
    const copy = { id: "pair-1", ownership: "CENTER", activityType: "FIRST_SOUND", title: "Б или П — копия", instructionText: "С какого звука начинается слово?", status: "ACTIVE", options: [], gameConfig: { groupLabels: ["Б", "П"], generate: true, level: 2 }, templateUsageCount: 0, createdAt: "2026-12-04T00:00:00Z", updatedAt: "2026-12-04T00:00:00Z" };
    vi.stubGlobal("fetch", withAuth((url, init) => {
      if (url.endsWith("/exercises/pair-1")) { if (init?.body) submitted = JSON.parse(String(init.body)); return json(copy); }
      return url.endsWith("/exercises/pair-1/skills") ? json({ exerciseId: "pair-1", skillIds: [] }) : undefined;
    }));
    renderAt("/content/exercises/pair-1", <Route path="/content/exercises/:exerciseId" element={<ExerciseEditorPage />} />);
    expect(await screen.findByText("Буквы: Б, П")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Уровень сложности"), { target: { value: "1" } });
    fireEvent.click(screen.getByRole("button", { name: "Сохранить" }));
    await waitFor(() => expect(submitted).toMatchObject({ gameConfig: { generate: true, level: 1, groupLabels: ["Б", "П"] } }));
  });
});

describe("CRM integration settings", () => {
  it("tests a key before connecting and never renders the saved key", async () => {
    let submitted: unknown;
    const savedIntegration = { id: "crm-1", type: "CUSTOM_CRM", name: "CRM", baseUrl: "https://crm.example.kz", status: "ACTIVE", hasCredential: true };
    vi.stubGlobal("fetch", vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url.includes("/refresh")) return Promise.resolve(json(auth));
      if (url.includes("/auth/me")) return Promise.resolve(json({ user: auth.user, centers: auth.centers, activeCenter: auth.activeCenter }));
      // After a successful POST the server returns the saved integration on refetch.
      if (url.endsWith("/integrations/crm") && (!init?.method || init.method === "GET")) return Promise.resolve(submitted ? json(savedIntegration) : empty());
      if (url.endsWith("/integrations/crm/test")) return Promise.resolve(json({ status: "SUCCESS" }));
      if (url.endsWith("/integrations/crm") && init?.method === "POST") { submitted = JSON.parse(String(init.body)); return Promise.resolve(json(savedIntegration)); }
      return Promise.resolve(json({}));
    }));
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ToastProvider><AuthProvider><MemoryRouter><CrmIntegrationPage /></MemoryRouter></AuthProvider></ToastProvider></QueryClientProvider>);
    expect(await screen.findByRole("heading", { name: "CRM" })).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Адрес CRM"), { target: { value: "https://crm.example.kz" } });
    fireEvent.change(screen.getByLabelText("API-ключ"), { target: { value: "one-time-crm-key" } });
    fireEvent.click(screen.getByRole("button", { name: "Проверить подключение" }));
    expect((await screen.findAllByText("Подключение подтверждено")).length).toBeGreaterThan(0);
    fireEvent.click(screen.getByRole("button", { name: "Подключить" }));
    await waitFor(() => expect(submitted).toMatchObject({ baseUrl: "https://crm.example.kz", apiKey: "one-time-crm-key" }));
    expect(screen.queryByText("one-time-crm-key")).not.toBeInTheDocument();
    expect(await screen.findByText("••••••••••••")).toBeInTheDocument();
  });
});

const child = { id: "k1", firstName: "Амир", lastName: "Б.", status: "ARCHIVED", createdAt: "2026-01-01T00:00:00Z", updatedAt: "2026-01-01T00:00:00Z" };
function withAuth(fetchImpl: (url: string, init?: RequestInit) => Response | undefined) {
  return vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    if (url.includes("/refresh")) return Promise.resolve(json(auth));
    if (url.includes("/auth/me")) return Promise.resolve(json({ user: auth.user, centers: auth.centers, activeCenter: auth.activeCenter }));
    return Promise.resolve(fetchImpl(url, init) ?? json([]));
  });
}
function renderAt(path: string, routes: React.ReactNode) {
  return render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ToastProvider><AuthProvider><MemoryRouter initialEntries={[path]}><Routes>{routes}</Routes></MemoryRouter></AuthProvider></ToastProvider></QueryClientProvider>);
}

describe("children", () => {
  it("opens a child by clicking anywhere on the row", async () => {
    vi.stubGlobal("fetch", withAuth((url) => url.includes("/children?") ? json([child]) : undefined));
    renderAt("/children", <><Route path="/children" element={<ChildrenPage />} /><Route path="/children/:childId" element={<div>Карточка открыта</div>} /></>);
    fireEvent.click(await screen.findByRole("tab", { name: /Архив/ }));
    fireEvent.click(await screen.findByText("Амир Б."));
    expect(await screen.findByText("Карточка открыта")).toBeInTheDocument();
    expect(screen.queryByText("Открыть")).not.toBeInTheDocument();
  });

  it("deletes an archived child from the row menu with a short question", async () => {
    let deleted = false;
    vi.stubGlobal("fetch", withAuth((url, init) => {
      if (init?.method === "DELETE" && url.endsWith("/children/k1")) { deleted = true; return empty(); }
      return url.includes("/children?") ? json(deleted ? [] : [child]) : undefined;
    }));
    renderAt("/children", <Route path="/children" element={<ChildrenPage />} />);
    fireEvent.click(await screen.findByRole("tab", { name: /Архив/ }));
    await screen.findByText("Амир Б.");
    await waitFor(() => expect(screen.getByRole("button", { name: "Действия: Амир Б." })).toBeInTheDocument());
    fireEvent.click(screen.getByRole("button", { name: "Действия: Амир Б." }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Удалить навсегда" }));
    expect(screen.getByRole("dialog", { name: "Удалить навсегда?" })).toBeInTheDocument();
    expect(within(screen.getByRole("dialog")).queryByRole("textbox")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Удалить" }));
    // The row disappears at once; the request waits until «Отменить» is no longer offered.
    expect(await screen.findByText("В архиве пока никого нет")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Отменить" })).toBeInTheDocument();
    expect(deleted).toBe(false);
    await waitFor(() => expect(deleted).toBe(true), { timeout: 8000 });
  }, 12000);

  it("brings a deleted child back with «Отменить»", async () => {
    let deleted = false;
    vi.stubGlobal("fetch", withAuth((url, init) => {
      if (init?.method === "DELETE") { deleted = true; return empty(); }
      return url.includes("/children?") ? json([{ ...child, status: "ACTIVE" }]) : undefined;
    }));
    renderAt("/children", <Route path="/children" element={<ChildrenPage />} />);
    await screen.findByText("Амир Б.");
    fireEvent.click(screen.getByRole("button", { name: "Действия: Амир Б." }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Удалить навсегда" }));
    fireEvent.click(screen.getByRole("button", { name: "Удалить" }));
    await waitFor(() => expect(screen.queryByText("Амир Б.")).not.toBeInTheDocument());
    fireEvent.click(screen.getByRole("button", { name: "Отменить" }));
    expect(await screen.findByText("Амир Б.")).toBeInTheDocument();
    expect(deleted).toBe(false);
  });

  it("shows the ABLLS map with goals, pulls CRM scores and saves only changed scores", async () => {
    const skill = (id: string, code: string, title: string, score?: number, isGoal = false) => ({ id, code, title, subdomain: "Логическое мышление", maxScore: 4, tablet: "FULL", score, isGoal, practice: { attempts: 4, correct: 3 } });
    const profile = { childId: "k1", practiceSince: "2026-11-04T00:00:00Z", crmLinked: true, lastAssessment: { id: "a1", assessedOn: "2026-11-20", scoredCount: 2, createdAt: "2026-11-20T00:00:00Z", specialistName: "А. Серикова" },
      categories: [{ code: "ABLLS_13", letter: "13", name: "Академическая готовность", total: 2, scored: 1, acquired: 1, prompted: 0, acquiredDelta: 1, skills: [skill("s1", "1267", "Находит пару предметов", 4), skill("s4", "1272", "Определяет лишний предмет", undefined, true)] }],
      goals: [{ id: "g1", skillId: "s4", code: "1272", title: "Определяет лишний предмет", category: "ABLLS_13", status: "ACTIVE", createdAt: "2026-11-20T00:00:00Z" }] };
    let posted: unknown; let synced = false;
    vi.stubGlobal("fetch", withAuth((url, init) => {
      if (url.endsWith("/skill-assessments") && init?.method === "POST") { posted = JSON.parse(String(init.body)); return json({ summary: profile.lastAssessment, scores: [] }, 201); }
      if (url.endsWith("/skills/sync-crm") && init?.method === "POST") { synced = true; return json({ status: "UPDATED", imported: 12, skipped: 0 }); }
      if (url.endsWith("/children/k1")) return json({ ...child, status: "ACTIVE" });
      if (url.endsWith("/children/k1/skills")) return json(profile);
      return undefined;
    }));
    renderAt("/children/k1", <Route path="/children/:childId" element={<ChildDetailsPage />} />);
    expect(await screen.findByText("Карта навыков ABLLS")).toBeInTheDocument();
    expect(screen.getByText("1272", { selector: ".skill-cell" })).toHaveClass("goal");
    expect(screen.getByText("1267", { selector: ".skill-cell" })).toHaveClass("lvl-s4");
    expect(screen.getByText(/3 из 4 верно/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Обновить из CRM" }));
    await waitFor(() => expect(synced).toBe(true));
    fireEvent.click(screen.getByRole("button", { name: "Провести оценку" }));
    fireEvent.click(within(screen.getByRole("radiogroup", { name: "Определяет лишний предмет" })).getByRole("radio", { name: "2" }));
    fireEvent.click(screen.getByRole("button", { name: "Сохранить оценку" }));
    await waitFor(() => expect(posted).toMatchObject({ scores: [{ skillId: "s4", score: 2 }] }));
  });
});

describe("devices list", () => {
  it("hides delete for connected tablets and removes an unlinked one after a short question", async () => {
    tokenStore.set("access-token"); let deleted = false;
    vi.stubGlobal("fetch", vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      if (init?.method === "DELETE") { deleted = true; return Promise.resolve(empty()); }
      return Promise.resolve(json(deleted ? [device] : [device, { ...device, id: "old", name: "Старый планшет", status: "UNLINKED" }]));
    }));
    render(<TestProviders><DevicesPage /></TestProviders>);
    await screen.findByText("Старый планшет");
    expect(screen.queryByRole("button", { name: `Действия: ${device.name}` })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Действия: Старый планшет" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Удалить из списка" }));
    fireEvent.click(screen.getByRole("button", { name: "Удалить" }));
    await waitFor(() => expect(screen.queryByText("Старый планшет")).not.toBeInTheDocument());
  });
});
