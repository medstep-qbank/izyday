import { test } from "node:test";
import assert from "node:assert/strict";
import { generateCode, normalizeCode, hashCode, generateKeyPair, signToken, verifyToken, ALPHABET } from "../src/license.ts";

test("генерация: формат и алфавит", () => {
  const codes = new Set<string>();
  for (let i = 0; i < 1000; i++) {
    const c = generateCode();
    assert.match(c, /^[0-9A-HJKMNP-TV-Z]{4}-[0-9A-HJKMNP-TV-Z]{4}-[0-9A-HJKMNP-TV-Z]{4}$/);
    codes.add(c);
  }
  assert.equal(codes.size, 1000);
  assert.equal(ALPHABET.length, 32);
});

test("нормализация: регистр, пробелы, дефисы, похожие буквы", async () => {
  assert.equal(normalizeCode("ab12-cd34-ef56"), "AB12CD34EF56");
  assert.equal(normalizeCode(" AB12 CD34 EF56 "), "AB12CD34EF56");
  assert.equal(normalizeCode("oi12-cd34-ef5l"), "0112CD34EF51");
  assert.equal(normalizeCode("AB12-CD34-EF5U"), null, "U нет в алфавите");
  assert.equal(normalizeCode("AB12-CD34"), null);
  assert.equal(await hashCode(normalizeCode("ab12-cd34-ef56")!), await hashCode(normalizeCode("AB12CD34EF56")!));
});

test("токены: подлинный, подделка, чужое устройство, истёкший", async () => {
  const { privateKey, publicKey } = await generateKeyPair();
  const now = Date.UTC(2026, 11, 4);
  const p = { type: "license" as const, deviceIdHash: "a".repeat(64), codeId: 7, issuedAt: now, expiresAt: now + 365 * 86400_000 };
  const t = await signToken(p, privateKey);

  assert.deepEqual(await verifyToken(t, publicKey, p.deviceIdHash, now), p);
  assert.equal(await verifyToken(t, publicKey, "b".repeat(64), now), null, "чужой deviceId");
  assert.equal(await verifyToken(t, publicKey, p.deviceIdHash, p.expiresAt), null, "истёк");

  // подделка: меняем срок в теле, подпись прежняя
  const [, sig] = t.split(".");
  const forgedBody = Buffer.from(JSON.stringify({ ...p, expiresAt: p.expiresAt * 2 })).toString("base64url");
  assert.equal(await verifyToken(forgedBody + "." + sig, publicKey, p.deviceIdHash, now), null);

  const other = await generateKeyPair();
  assert.equal(await verifyToken(await signToken(p, other.privateKey), publicKey, p.deviceIdHash, now), null, "чужой ключ");
  assert.equal(await verifyToken("мусор", publicKey, p.deviceIdHash, now), null);
});
