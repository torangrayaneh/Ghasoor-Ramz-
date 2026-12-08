require("dotenv").config();
const crypto = require("node:crypto");
const fs = require("node:fs");
const path = require("node:path");
const express = require("express");
const helmet = require("helmet");
const rateLimit = require("express-rate-limit");
const Database = require("better-sqlite3");

const PORT = Number(process.env.PORT || 8080);
const DB_PATH = process.env.LICENSE_DB_PATH || path.join(__dirname, "data", "licenses.sqlite");
const ADMIN_TOKEN = process.env.ADMIN_API_TOKEN || "";
const CODE_PEPPER = process.env.CODE_PEPPER || "";
const PRIVATE_KEY = (process.env.LICENSE_PRIVATE_KEY_PEM || "").replace(/\\n/g, "\n");
if (!ADMIN_TOKEN || ADMIN_TOKEN.length < 32) throw new Error("ADMIN_API_TOKEN must be at least 32 characters.");
if (!CODE_PEPPER || CODE_PEPPER.length < 32) throw new Error("CODE_PEPPER must be at least 32 characters.");
if (!PRIVATE_KEY.includes("BEGIN PRIVATE KEY")) throw new Error("LICENSE_PRIVATE_KEY_PEM is missing.");

fs.mkdirSync(path.dirname(DB_PATH), { recursive: true });
const db = new Database(DB_PATH);
db.pragma("journal_mode = WAL");
db.exec(`
  CREATE TABLE IF NOT EXISTS activation_codes (
    id TEXT PRIMARY KEY,
    code_hash TEXT NOT NULL UNIQUE,
    created_at INTEGER NOT NULL,
    note TEXT NOT NULL DEFAULT '',
    activated_at INTEGER,
    device_id TEXT,
    license_id TEXT
  );
  CREATE TABLE IF NOT EXISTS licenses (
    id TEXT PRIMARY KEY,
    activation_code_id TEXT NOT NULL UNIQUE,
    device_id TEXT NOT NULL,
    issued_at INTEGER NOT NULL,
    revoked_at INTEGER
  );
  CREATE INDEX IF NOT EXISTS idx_licenses_device ON licenses(device_id);
`);

const app = express();
app.disable("x-powered-by");
app.use(helmet());
app.use(express.json({ limit: "8kb" }));
app.use("/v1/activate", rateLimit({ windowMs: 15 * 60 * 1000, limit: 12, standardHeaders: true, legacyHeaders: false }));
const now = () => Math.floor(Date.now() / 1000);
const normalizeCode = value => String(value || "").trim().toUpperCase();
const hashCode = value => crypto.createHmac("sha256", CODE_PEPPER).update(normalizeCode(value)).digest("hex");
const safeEqual = (a, b) => {
  const aa = Buffer.from(String(a)); const bb = Buffer.from(String(b));
  return aa.length === bb.length && crypto.timingSafeEqual(aa, bb);
};
function admin(req, res, next) {
  const supplied = (req.get("authorization") || "").replace(/^Bearer\s+/i, "");
  if (!safeEqual(supplied, ADMIN_TOKEN)) return res.status(401).json({ error: "دسترسی مدیر مجاز نیست." });
  next();
}
function signLicense(license) {
  const bytes = Buffer.from(JSON.stringify(license), "utf8");
  const signature = crypto.sign("RSA-SHA256", bytes, PRIVATE_KEY);
  return { payload: bytes.toString("base64url"), signature: signature.toString("base64url") };
}
app.get("/health", (_req, res) => res.json({ ok: true, product: "ghasoor-ramz" }));
app.get("/admin", (_req, res) => res.set("Cache-Control", "no-store").sendFile(path.join(__dirname, "admin.html")));

app.post("/v1/activate", (req, res) => {
  try {
    const { activationCode, deviceId, productId } = req.body || {};
    if (productId !== "ghasoor-ramz" || typeof deviceId !== "string" || !/^[A-Za-z0-9_-]{32,64}$/.test(deviceId)) {
      return res.status(400).json({ error: "درخواست فعال‌سازی نامعتبر است." });
    }
    const normalized = normalizeCode(activationCode);
    if (!/^GR-[A-F0-9-]{16,40}$/.test(normalized)) return res.status(400).json({ error: "کد خرید معتبر نیست." });
    const row = db.prepare("SELECT * FROM activation_codes WHERE code_hash = ?").get(hashCode(normalized));
    if (!row) return res.status(404).json({ error: "کد خرید پیدا نشد یا قبلاً استفاده شده است." });
    if (row.activated_at && row.device_id !== deviceId) return res.status(409).json({ error: "این کد قبلاً روی دستگاه دیگری فعال شده است." });
    if (row.activated_at && row.device_id === deviceId) {
      const license = db.prepare("SELECT * FROM licenses WHERE id = ?").get(row.license_id);
      if (!license || license.revoked_at) return res.status(403).json({ error: "این مجوز غیرفعال شده است." });
      return res.json(signLicense({
        licenseId: license.id, productId: "ghasoor-ramz", deviceId,
        licenseType: "lifetime", maxDevices: 1, issuedAt: license.issued_at
      }));
    }
    const licenseId = "GRL-" + crypto.randomBytes(12).toString("hex").toUpperCase();
    const issuedAt = now();
    const activate = db.transaction(() => {
      const current = db.prepare("SELECT * FROM activation_codes WHERE id = ?").get(row.id);
      if (!current || current.activated_at) throw new Error("CODE_ALREADY_USED");
      db.prepare("UPDATE activation_codes SET activated_at=?, device_id=?, license_id=? WHERE id=?")
        .run(issuedAt, deviceId, licenseId, row.id);
      db.prepare("INSERT INTO licenses(id, activation_code_id, device_id, issued_at) VALUES(?,?,?,?)")
        .run(licenseId, row.id, deviceId, issuedAt);
    });
    try { activate(); } catch (_e) { return res.status(409).json({ error: "این کد هم‌زمان روی دستگاه دیگری فعال شده است." }); }
    return res.json(signLicense({
      licenseId, productId: "ghasoor-ramz", deviceId,
      licenseType: "lifetime", maxDevices: 1, issuedAt
    }));
  } catch (_e) {
    return res.status(500).json({ error: "خطای داخلی سرویس فعال‌سازی." });
  }
});

app.post("/v1/admin/codes", admin, (req, res) => {
  const count = Math.max(1, Math.min(100, Number(req.body?.count || 1)));
  const note = String(req.body?.note || "").slice(0, 120);
  const insert = db.prepare("INSERT INTO activation_codes(id, code_hash, created_at, note) VALUES(?,?,?,?)");
  const codes = [];
  const create = db.transaction(() => {
    for (let i = 0; i < count; i++) {
      const code = "GR-" + crypto.randomBytes(10).toString("hex").toUpperCase().match(/.{1,4}/g).join("-");
      insert.run(crypto.randomUUID(), hashCode(code), now(), note);
      codes.push(code);
    }
  });
  create();
  res.status(201).json({ product: "ghasoor-ramz", licenseType: "lifetime", maxDevices: 1, codes });
});

app.get("/v1/admin/licenses", admin, (_req, res) => {
  const rows = db.prepare(`
    SELECT l.id AS licenseId, l.device_id AS deviceId, l.issued_at AS issuedAt,
           l.revoked_at AS revokedAt, c.note AS note
    FROM licenses l JOIN activation_codes c ON c.id=l.activation_code_id
    ORDER BY l.issued_at DESC LIMIT 500
  `).all();
  res.json({ licenses: rows });
});

app.post("/v1/admin/licenses/:id/revoke", admin, (req, res) => {
  const result = db.prepare("UPDATE licenses SET revoked_at=? WHERE id=? AND revoked_at IS NULL").run(now(), req.params.id);
  if (!result.changes) return res.status(404).json({ error: "مجوز پیدا نشد یا قبلاً غیرفعال شده است." });
  res.json({ ok: true, licenseId: req.params.id });
});

app.use((_req, res) => res.status(404).json({ error: "مسیر پیدا نشد." }));
app.listen(PORT, "0.0.0.0", () => console.log("Ghasoor license API listening on " + PORT));
