// Разбор JSON-ответов kgma.kg в единый формат (см. docs/source.md).

export interface Lesson {
  lessonKey: string;
  groupId: string;
  date: string;        // YYYY-MM-DD
  startTime: string;   // HH:mm, Бишкек
  endTime: string;
  subject: string;
  subjectCode: string; // поле sd сайта — стабильнее названия
  lessonType: string;  // Лекция / Практика
  topic?: string;      // поле m: модуль/тема
  isExam?: boolean;
  teacher?: string;    // сайт не отдаёт, только ручной ввод
  building?: string;
  room?: string;
  rawText: string;     // исходная строка места
  stream?: string[];   // id групп потока
  contentHash: string;
}

export interface Faculty {
  id: string;
  name: string;
  short: string;
  courses: { course: number; groups: { id: string; name: string }[] }[];
}

export async function sha256(text: string): Promise<string> {
  const buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

/** Сайт отдаёт JSON с переводом строки в начале и типом text/html. */
function parseJson(text: string): any {
  const j = JSON.parse(text.trim());
  if (!j || typeof j !== "object" || Array.isArray(j)) throw new Error("ответ не объект");
  return j;
}

export function parseGroups(text: string): Faculty[] {
  const j = parseJson(text);
  if (!Array.isArray(j.faculty) || !j.groups) throw new Error("нет faculty/groups");
  const out: Faculty[] = j.faculty.map((f: any) => {
    const byCourse = j.groups[f.i] ?? {};
    const courses = Object.keys(byCourse)
      .map((c) => ({
        course: Number(c),
        groups: Object.values(byCourse[c] as Record<string, any>)
          .map((g) => ({ id: String(g.i), name: String(g.n) }))
          .sort((a, b) => a.name.localeCompare(b.name, "ru", { numeric: true })),
      }))
      .filter((c) => c.groups.length > 0)
      .sort((a, b) => a.course - b.course);
    return { id: String(f.i), name: String(f.n), short: String(f.s ?? f.n), courses };
  });
  if (out.length === 0) throw new Error("пустой список факультетов");
  return out;
}

const ROOM_RE = /ауд|каб|зал|комн/i;

/** «СУНКБ, корп.-5, 3 этаж, Учебная ауд.-322 (тер.ст.)» → корпус «СУНКБ», аудитория «Учебная ауд.-322 (тер.ст.)». */
export function splitPlace(raw: string): { building?: string; room?: string } {
  const parts = raw.split(",").map((p) => p.trim()).filter(Boolean);
  if (parts.length === 0) return {};
  const room = parts.find((p) => ROOM_RE.test(p));
  if (parts.length === 1) return room ? { room } : { building: parts[0] };
  return { building: parts[0], room };
}

export type ScheduleResult =
  | { kind: "ok"; lessons: Lesson[] }
  | { kind: "empty"; message: string };

const TIME_RE = /^(\d{1,2}):(\d{2})\s*-\s*(\d{1,2}):(\d{2})$/;
const hhmm = (h: string, m: string) => `${h.padStart(2, "0")}:${m}`;

/** Бросает исключение, если ответ непонятный: тогда старые данные не трогаем. */
export async function parseSchedule(text: string, groupId: string): Promise<ScheduleResult> {
  const j = parseJson(text);
  if (j.error) throw new Error("сайт вернул ошибку: " + (j.error.msg ?? JSON.stringify(j.error)));
  if (typeof j.message === "string") return { kind: "empty", message: j.message };

  const lessons: Lesson[] = [];
  for (const day of Object.values(j) as any[]) {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(day?.d)) throw new Error("плохая дата: " + day?.d);
    for (const l of Object.values(day.l ?? {}) as any[]) {
      const t = TIME_RE.exec(String(l.tm ?? "").trim());
      if (!t || !l.d) throw new Error("плохая пара: " + JSON.stringify(l));
      const rawText = String(l.r ?? "").trim();
      const base = {
        groupId,
        date: day.d,
        startTime: hhmm(t[1], t[2]),
        endTime: hhmm(t[3], t[4]),
        subject: String(l.d).trim(),
        subjectCode: String(l.sd ?? "").trim(),
        lessonType: String(l.t ?? "").trim(),
        ...(l.m ? { topic: String(l.m).trim() } : {}),
        ...(l.e === true ? { isExam: true } : {}),
        ...splitPlace(rawText),
        rawText,
        ...(Array.isArray(l.g) && l.g.length ? { stream: l.g.map(String).sort() } : {}),
      };
      const lessonKey = (await sha256(
        [groupId, base.date, base.startTime, base.subjectCode || base.subject, base.lessonType].join("|"),
      )).slice(0, 16);
      const contentHash = (await sha256(JSON.stringify(base))).slice(0, 16);
      lessons.push({ lessonKey, ...base, contentHash });
    }
  }
  lessons.sort((a, b) => (a.date + a.startTime).localeCompare(b.date + b.startTime));
  return { kind: "ok", lessons };
}
