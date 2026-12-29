export type DeviceRole = "CHILD" | "SPECIALIST";
export type DeviceStatus = "ACTIVE" | "BLOCKED" | "UNLINKED";
export type CatalogStatus = "ACTIVE" | "ARCHIVED";
export type ContentOwnership = "SYSTEM" | "CENTER";
export type ActivityType = "SINGLE_CHOICE" | "WHITEBOARD" | "ODD_ONE" | "REMEMBER" | "MEMORY" | "SORT" | "WORD_BUILD" | "MAZE" | "POP" | "SYLLABLES" | "SHADOW" | "COUNT"
  | "MATH" | "PAIRS" | "PARTS" | "TYPE_WORD" | "PHONETICS" | "LABEL_SCENE" | "BASKET" | "CATEGORY_HOUSE" | "MISSING" | "PARKING" | "ARROWS"
  | "HEIGHTS" | "CLOCK" | "SEQUENCE" | "DIRECTIONS" | "GRID_MATH"
  | "FIRST_SOUND" | "INSERT_LETTER" | "SPLIT_CHOICE" | "SPLIT_WORD" | "FIND_WORDS" | "SORT_LETTERS" | "SAY_WORD" | "TOWERS";
/** Game types are shown, listed and added to templates in the cabinet; most are authored only by Oyla. */
export const GAME_ACTIVITY_TYPES: readonly ActivityType[] = ["ODD_ONE", "REMEMBER", "MEMORY", "SORT", "WORD_BUILD", "MAZE", "POP", "SYLLABLES", "SHADOW", "COUNT", "MATH", "PAIRS", "PARTS", "TYPE_WORD", "PHONETICS", "LABEL_SCENE", "BASKET", "CATEGORY_HOUSE", "MISSING", "PARKING", "ARROWS", "HEIGHTS", "CLOCK", "SEQUENCE", "DIRECTIONS", "GRID_MATH",
  "FIRST_SOUND", "INSERT_LETTER", "SPLIT_CHOICE", "SPLIT_WORD", "FIND_WORDS", "SORT_LETTERS", "SAY_WORD", "TOWERS"];
export const isGameActivity = (type?: ActivityType) => type !== undefined && GAME_ACTIVITY_TYPES.includes(type);
/** Generated-only games a centre creates itself: the server draws a new variant per lesson, the centre picks the level (and the GRID_MATH operator). */
export const CENTER_GENERATED_TYPES: readonly ActivityType[] = ["HEIGHTS", "CLOCK", "SEQUENCE", "DIRECTIONS", "GRID_MATH",
  "FIRST_SOUND", "INSERT_LETTER", "SPLIT_CHOICE", "SPLIT_WORD", "FIND_WORDS", "SORT_LETTERS", "SAY_WORD", "TOWERS"];
export const isCenterGenerated = (type?: ActivityType) => type !== undefined && CENTER_GENERATED_TYPES.includes(type);
export type GridMathOp = "+" | "-" | "±";
export const GRID_MATH_OPS: readonly { value: GridMathOp; label: string }[] = [
  { value: "+", label: "+ сложение" },
  { value: "-", label: "− вычитание" },
  { value: "±", label: "± сложение и вычитание" },
];
const ACTIVITY_TYPE_LABELS: Record<ActivityType, string> = {
  SINGLE_CHOICE: "Выбор картинки",
  WHITEBOARD: "Белая доска",
  ODD_ONE: "Что лишнее",
  REMEMBER: "Запомни и найди",
  MEMORY: "Найди пару",
  SORT: "Разложи по группам",
  WORD_BUILD: "Собери слово",
  MAZE: "Лабиринт",
  POP: "Лопни шарики",
  SYLLABLES: "Слоги",
  SHADOW: "Найди тень",
  COUNT: "Сколько?",
  MATH: "Примеры",
  PAIRS: "Сколько пар",
  PARTS: "Угадай по частям",
  TYPE_WORD: "Напечатай слово",
  PHONETICS: "Раскрась звуки",
  LABEL_SCENE: "Подпиши предметы",
  BASKET: "Собери корзинку",
  CATEGORY_HOUSE: "Домик категорий",
  MISSING: "Что пропало",
  PARKING: "Парковка по цветам",
  ARROWS: "Дорожка стрелками",
  HEIGHTS: "Кто выше?",
  CLOCK: "Который час?",
  SEQUENCE: "По порядку",
  DIRECTIONS: "Куда едет машина?",
  GRID_MATH: "Сложи узоры",
  FIRST_SOUND: "Первый звук",
  INSERT_LETTER: "Вставь букву",
  SPLIT_CHOICE: "Где слоги?",
  SPLIT_WORD: "Раздели слово",
  FIND_WORDS: "Найди слова",
  SORT_LETTERS: "Буквы по корзинам",
  SAY_WORD: "Придумай слово",
  TOWERS: "Собери башенки",
};
export const activityTypeLabel = (type?: ActivityType | string) => (type && ACTIVITY_TYPE_LABELS[type as ActivityType]) || "Выбор картинки";
export type MediaType = "IMAGE" | "AUDIO";

export interface User {
  id: string;
  email: string;
  firstName: string;
  lastName?: string;
  status: "ACTIVE" | "BLOCKED";
}

export interface Center {
  id: string;
  name: string;
  slug: string;
  status: string;
  timezone: string;
}

export interface Membership {
  center: Center;
  role: "OWNER" | "ADMIN" | "METHODIST" | "SPECIALIST";
  status: string;
}

export interface AuthResponse {
  user: User;
  centers: Membership[];
  activeCenter?: Center;
  accessToken: string;
  refreshToken?: string;
  accessTokenExpiresAt: string;
}

export interface MeResponse {
  user: User;
  centers: Membership[];
  activeCenter?: Center;
}

export interface Device {
  id: string;
  name: string;
  role: DeviceRole;
  status: DeviceStatus;
  appVersion?: string;
  androidVersion?: string;
  model?: string;
  lastSeenAt?: string;
  activatedAt?: string;
  isOnline: boolean;
}

export interface ActivationCode {
  id: string;
  activationCode: string;
  expiresAt: string;
  deviceName: string;
  deviceRole: DeviceRole;
}

export interface Child {
  id: string;
  firstName: string;
  lastName?: string;
  birthDate?: string;
  status: CatalogStatus;
  createdAt: string;
  updatedAt: string;
  source?: ChildDataSource;
}

export type IntegrationStatus = "ACTIVE" | "DISABLED" | "ERROR";
export interface CrmIntegration { id: string; type: "CUSTOM_CRM"; name: string; baseUrl: string; status: IntegrationStatus; hasCredential: boolean; lastConnectionCheckAt?: string; lastSuccessfulSyncAt?: string; }
export type CrmConnectionTestStatus = "SUCCESS" | "AUTH_FAILED" | "UNREACHABLE" | "INVALID_RESPONSE" | "TIMEOUT" | "TLS_ERROR";
export interface CrmConnectionTest { status: CrmConnectionTestStatus; }
export type CrmChildImportState = "NOT_IMPORTED" | "IMPORTED" | "UPDATE_AVAILABLE" | "ARCHIVED_EXTERNAL";
export interface CrmChildPreview { externalId: string; firstName: string; lastName: string; birthDate: string; status: "ACTIVE" | "ARCHIVED"; externalUpdatedAt: string; importState: CrmChildImportState; localChildId?: string; }
export interface CrmChildrenPreview { children: CrmChildPreview[]; }
export interface CrmImportResult { imported: number; updated: number; skipped: number; }
export interface CrmSyncResult { checked: number; updated: number; archived: number; restored: number; unchanged: number; errors: number; }
export interface ChildDataSource { provider: "CRM"; integrationStatus: IntegrationStatus; lastSyncedAt?: string; crmManaged: boolean; }

export interface Specialist {
  id: string;
  firstName: string;
  lastName?: string;
  specialization?: string;
  status: CatalogStatus;
  createdAt: string;
  updatedAt: string;
}

export type LessonStatus = "WAITING_FOR_CHILD" | "READY" | "COMPLETED" | "CANCELLED" | "EXPIRED";

/** Web history deliberately excludes session/device access tokens and legacy connection codes. */
export interface Lesson {
  id: string;
  childId: string;
  childName: string;
  specialistId: string;
  specialistName: string;
  status: LessonStatus;
  startedAt: string;
  completedAt?: string;
  durationMs?: number;
  exerciseCount: number;
  templateName?: string;
}

export interface MediaAsset { id: string; ownership: ContentOwnership; type: MediaType; originalFilename: string; mimeType: string; sizeBytes: number; url: string; createdAt: string; }
export interface ContentExerciseOption { id: string; label?: string; imageAssetId?: string; imageUrl?: string; localImageAssetKey?: string; sortOrder: number; isCorrect: boolean; groupKey?: "A" | "B"; sequenceIndex?: number; }
export interface GameExerciseConfig { groupLabels: string[]; showTargetMs?: number; mazeLayout?: "wave" | "zigzag" | "spiral"; imageAssetKey?: string; imageAssetId?: string; imageUrl?: string; targetOptionId?: string; syllables?: string[]; countValue?: number;
  /** A fresh random variant is generated on the server for every lesson. */
  generate?: boolean; level?: number; mathOp?: string; operandA?: number; operandB?: number; word?: string; category?: string; categoryLabel?: string;
  requirements?: { imageAssetKey: string; label: string; count: number }[]; container?: string; gridSize?: number; startCell?: number; blockedCells?: number[]; diagonals?: boolean; sound?: string; }
export type WhiteboardColor = "BLACK" | "BLUE" | "GREEN" | "RED" | "ORANGE" | "PURPLE";
export type WhiteboardBrushSize = "THIN" | "MEDIUM" | "THICK";
export type WhiteboardTraceTemplate = "sun" | "house" | "fish" | "star" | "flower" | "heart";
export interface WhiteboardExerciseConfig { backgroundAssetId?: string; backgroundUrl?: string; childDrawingInitiallyEnabled: boolean; availableColors: WhiteboardColor[]; defaultColor: WhiteboardColor; defaultBrushSize: WhiteboardBrushSize; allowEraser: boolean; allowClear: boolean; traceTemplate?: WhiteboardTraceTemplate | null; }
export interface ContentExercise { id: string; ownership: ContentOwnership; activityType: ActivityType; title: string; instructionText: string; instructionAudioAssetId?: string; audioUrl?: string; localAudioAssetKey?: string; status: CatalogStatus; options: ContentExerciseOption[]; whiteboardConfig?: WhiteboardExerciseConfig; gameConfig?: GameExerciseConfig; templateUsageCount: number; createdAt: string; updatedAt: string; }
export interface LessonTemplateItem { id: string; exerciseId: string; position: number; exerciseTitle?: string; activityType?: ActivityType; }
export interface LessonTemplate { id: string; ownership: ContentOwnership; name: string; description?: string; status: CatalogStatus; exerciseCount: number; items: LessonTemplateItem[]; createdAt: string; updatedAt: string; }

export interface LessonExercise {
  position: number;
  exerciseId: string;
  instructionText: string;
  status: string;
  attemptCount: number;
  incorrectAttempts: number;
  timeToCorrectMs?: number;
  activityType: ActivityType;
  durationMs?: number;
  strokeCount?: number;
  childStrokeCount?: number;
  specialistStrokeCount?: number;
}

export interface LessonDetails {
  lesson: Lesson;
  specialistDeviceId: string;
  specialistDeviceName: string;
  childDeviceId: string;
  childDeviceName: string;
  exercises: LessonExercise[];
}

export interface ApiErrorBody {
  code: string;
  message: string;
  details?: string;
  requestId?: string;
}

export class ApiError extends Error {
  constructor(public readonly status: number, public readonly body: ApiErrorBody) {
    super(body.message);
  }
}

/** A domain of the centre's ABLLS map: "ABLLS_01" … "ABLLS_14". */
export type SkillCategoryCode = string;
export type SkillLevel = "NOT_ACQUIRED" | "PROMPTED" | "ACQUIRED";
export type SkillGoalStatus = "ACTIVE" | "ACHIEVED" | "REMOVED";
/** Whether the skill can be practised and measured on the tablet. */
export type SkillTablet = "FULL" | "PARTIAL" | "NONE";
export type SkillAssessmentSource = "OYLA" | "CRM";
/** A skill of the ABLLS map; code is its number in the CRM, scores run 0..maxScore. */
export interface Skill { id: string; code: string; title: string; category: SkillCategoryCode; subdomain: string; maxScore: number; tablet: SkillTablet; }
export interface SkillCategory { code: SkillCategoryCode; letter: string; name: string; skills: Skill[]; }
export interface ExerciseSkills { exerciseId: string; skillIds: string[]; }
export interface SkillPractice { attempts: number; correct: number; lastPracticedAt?: string; }
export interface ChildSkill { id: string; code: string; title: string; subdomain: string; maxScore: number; tablet: SkillTablet; score?: number; previousScore?: number; level?: SkillLevel; previousLevel?: SkillLevel; assessedOn?: string; source?: SkillAssessmentSource; isGoal: boolean; practice?: SkillPractice; }
export interface ChildSkillCategory { code: SkillCategoryCode; letter: string; name: string; total: number; scored: number; acquired: number; prompted: number; acquiredDelta: number; skills: ChildSkill[]; }
export interface SkillAssessmentSummary { id: string; assessedOn: string; specialistId?: string; specialistName?: string; note?: string; scoredCount: number; createdAt: string; source?: SkillAssessmentSource; }
export interface SkillAssessment { summary: SkillAssessmentSummary; scores: Array<{ skillId: string; code: string; score: number; level: SkillLevel }>; }
export interface SkillGoal { id: string; skillId: string; code: string; title: string; category: SkillCategoryCode; status: SkillGoalStatus; createdAt: string; closedAt?: string; }
export interface ChildSkillProfile { childId: string; categories: ChildSkillCategory[]; lastAssessment?: SkillAssessmentSummary; previousAssessment?: SkillAssessmentSummary; goals: SkillGoal[]; practiceSince: string; crmLinked?: boolean; }
export interface CrmSkillSync { status: "UPDATED" | "UNCHANGED" | "EMPTY"; imported: number; skipped: number; assessment?: SkillAssessmentSummary; }
