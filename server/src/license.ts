// Коды активации и подписанные токены (Ed25519).
// Этот же файл используется CLI в /tools, поэтому без зависимостей от Worker.

export const ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"; // Crockford Base32: без I, L, O, U

/** XXXX-XXXX-XXXX. 256 делится на 32, поэтому `байт & 31` даёт равномерное распределение. */
export function generateCode(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(12));
  const s = [...bytes].map((b) => ALPHABET[b & 31]).join("");
  return `${s.slice(0, 4)}-${s.slice(4, 8)}-${s.slice(8)}`;
}

/** Нечувствительно к регистру, пробелам и дефисам; I/L → 1, O → 0 (по Crockford). null — если код невозможен. */
export function normalizeCode(input: string): string | null {
  const s = String(input).toUpperCase().replace(/[\s\-]/g, "").replace(/[IL]/g, "1").replace(/O/g, "0");
  if (s.length !== 12) return null;
  for (const ch of s) if (!ALPHABET.includes(ch)) return null;
  return s;
}

export async function hashCode(normalized: string): Promise<string> {
  const buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(normalized));
  return [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

export interface TokenPayload {
  type: "license" | "trial";
  deviceIdHash: string;
  codeId?: number;
  issuedAt: number;  // мс, серверное время — приложение использует его против перевода часов
  expiresAt: number; // мс
}

const b64url = (bytes: Uint8Array) =>
  btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
const fromB64 = (s: string) => {
  const b = atob(s.replace(/-/g, "+").replace(/_/g, "/"));
  return Uint8Array.from(b, (c) => c.charCodeAt(0));
};

/** Ключи: приватный — PKCS8 в base64 (секрет Worker), публичный — 32 байта raw в base64 (вшит в приложение). */
export async function generateKeyPair(): Promise<{ privateKey: string; publicKey: string }> {
  const kp = (await crypto.subtle.generateKey({ name: "Ed25519" }, true, ["sign", "verify"])) as CryptoKeyPair;
  const priv = new Uint8Array((await crypto.subtle.exportKey("pkcs8", kp.privateKey)) as ArrayBuffer);
  const pub = new Uint8Array((await crypto.subtle.exportKey("raw", kp.publicKey)) as ArrayBuffer);
  return { privateKey: btoa(String.fromCharCode(...priv)), publicKey: btoa(String.fromCharCode(...pub)) };
}

/** Токен = base64url(JSON) + "." + base64url(подпись байтов JSON). */
export async function signToken(payload: TokenPayload, privateKeyB64: string): Promise<string> {
  const key = await crypto.subtle.importKey("pkcs8", fromB64(privateKeyB64), { name: "Ed25519" }, false, ["sign"]);
  const body = new TextEncoder().encode(JSON.stringify(payload));
  const sig = new Uint8Array(await crypto.subtle.sign("Ed25519", key, body));
  return b64url(body) + "." + b64url(sig);
}

/** Та же проверка, что в приложении: подпись, устройство, срок. */
export async function verifyToken(
  token: string, publicKeyB64: string, deviceIdHash: string, now: number,
): Promise<TokenPayload | null> {
  try {
    const [body, sig] = token.split(".");
    const key = await crypto.subtle.importKey("raw", fromB64(publicKeyB64), { name: "Ed25519" }, false, ["verify"]);
    const bodyBytes = fromB64(body);
    if (!(await crypto.subtle.verify("Ed25519", key, fromB64(sig), bodyBytes))) return null;
    const p = JSON.parse(new TextDecoder().decode(bodyBytes)) as TokenPayload;
    if (p.deviceIdHash !== deviceIdHash || !(now < p.expiresAt)) return null;
    return p;
  } catch {
    return null;
  }
}
