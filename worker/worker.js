// Aviko Beat catalog + Telegram bot on Cloudflare Workers (free plan, KV storage).
// GET  /catalog/catalog.json, /catalog/app-config.json, /catalog/covers-index.json, /catalog/media/<file>
// POST /tg/<WEBHOOK_SECRET>   Telegram webhook: owners send an audio file -> added to the catalog.
// Bindings: KV namespace CAT; secrets TG_TOKEN, WEBHOOK_SECRET; var OWNERS (comma-separated Telegram ids).
// GET /setup/<WEBHOOK_SECRET> points the bot's webhook here. With no owner yet, the first /start becomes the owner (bot/owners.json).

const TYPES = { json: "application/json; charset=utf-8", mp3: "audio/mpeg", m4a: "audio/mp4", ogg: "audio/ogg", jpg: "image/jpeg", png: "image/png", lrc: "text/plain; charset=utf-8" };
const CORS = { "access-control-allow-origin": "*" };

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    if (url.pathname.startsWith("/catalog/") && (req.method === "GET" || req.method === "HEAD")) return serve(req, env, url.pathname.slice(1));
    if (url.pathname === `/tg/${env.WEBHOOK_SECRET}` && req.method === "POST") {
      try { await onUpdate(await req.json(), env, url.origin); } catch (e) { console.log("tg error", e && e.stack || e); }
      return new Response("ok");
    }
    if (url.pathname === `/setup/${env.WEBHOOK_SECRET}`) {
      const r = await tg(env, "setWebhook", { url: `${url.origin}/tg/${env.WEBHOOK_SECRET}`, allowed_updates: ["message"] });
      const me = await tg(env, "getMe", {});
      return new Response(JSON.stringify({ webhook: r.ok, bot: me.ok ? me.result.username : null }), { headers: { "content-type": "application/json" } });
    }
    if (url.pathname === "/") return new Response("Aviko Beat", { headers: CORS });
    return new Response("not found", { status: 404, headers: CORS });
  },
};

async function serve(req, env, key) {
  const ext = key.split(".").pop().toLowerCase();
  const type = TYPES[ext] || "application/octet-stream";
  const isMedia = key.startsWith("catalog/media/");
  const buf = await env.CAT.get(key, "arrayBuffer");
  if (!buf) return new Response("not found", { status: 404, headers: CORS });
  const total = buf.byteLength;
  const base = { ...CORS, "content-type": type, "accept-ranges": "bytes", "cache-control": isMedia ? "public, max-age=31536000, immutable" : "public, max-age=60" };
  const range = req.headers.get("range");
  const m = range && /^bytes=(\d*)-(\d*)$/.exec(range.trim());
  if (m) {
    let start = m[1] === "" ? Math.max(0, total - Number(m[2])) : Number(m[1]);
    let end = m[1] !== "" && m[2] !== "" ? Math.min(Number(m[2]), total - 1) : total - 1;
    if (start >= total || start > end) return new Response(null, { status: 416, headers: { ...base, "content-range": `bytes */${total}` } });
    const body = req.method === "HEAD" ? null : buf.slice(start, end + 1);
    return new Response(body, { status: 206, headers: { ...base, "content-range": `bytes ${start}-${end}/${total}`, "content-length": String(end - start + 1) } });
  }
  return new Response(req.method === "HEAD" ? null : buf, { headers: { ...base, "content-length": String(total) } });
}

// ---------- Telegram ----------
async function tg(env, method, body) {
  const r = await fetch(`https://api.telegram.org/bot${env.TG_TOKEN}/${method}`, { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(body) });
  return r.json();
}
const say = (env, chat, text) => tg(env, "sendMessage", { chat_id: chat, text });

async function loadCatalog(env) {
  const raw = await env.CAT.get("catalog/catalog.json");
  const c = raw ? JSON.parse(raw) : { version: 1, items: [], playlists: [], sections: [], serial: 0 };
  c.items = c.items || [];
  return c;
}
async function saveCatalog(env, c) {
  c.serial = (c.serial || 0) + 1;
  c.updated = new Date().toISOString().slice(0, 10);
  await env.CAT.put("catalog/catalog.json", JSON.stringify(c));
}
function slug(s) {
  return (s || "").toLowerCase().normalize("NFKD").replace(/[^a-z0-9\u0600-\u06ff]+/g, "-").replace(/^-+|-+$/g, "").slice(0, 60) || "song";
}

async function onUpdate(u, env, origin) {
  const msg = u.message || u.edited_message;
  if (!msg) return;
  const chat = msg.chat.id;
  let owners = String(env.OWNERS || "").split(",").map((s) => s.trim()).filter(Boolean);
  owners = owners.concat(JSON.parse((await env.CAT.get("bot/owners.json")) || "[]"));
  if (!owners.length && msg.text === "/start") {
    // The first person to /start a bot with no owner becomes its owner.
    await env.CAT.put("bot/owners.json", JSON.stringify([String(msg.from.id)]));
    owners = [String(msg.from.id)];
  }
  if (!owners.includes(String(msg.from && msg.from.id))) {
    if (msg.text === "/id" || msg.text === "/start") await say(env, chat, `شناسهٔ تلگرام تو: ${msg.from.id}`);
    return;
  }
  const text = (msg.text || "").trim();
  if (text === "/start" || text === "/help") {
    return say(env, chat, "اویکو بیت\nفایل صوتی بفرست تا به کاتالوگ اضافه شود (کپشن اختیاری: خواننده - نام آهنگ).\n/list فهرست آهنگ‌ها\n/del شناسه  حذف آهنگ");
  }
  if (text === "/list") {
    const c = await loadCatalog(env);
    if (!c.items.length) return say(env, chat, "کاتالوگ خالی است.");
    return say(env, chat, c.items.slice(-50).map((i) => `${i.id}\n  ${i.artist} - ${i.title}`).join("\n"));
  }
  if (text.startsWith("/del ")) {
    const id = text.slice(5).trim();
    const c = await loadCatalog(env);
    const item = c.items.find((i) => i.id === id);
    if (!item) return say(env, chat, "این شناسه پیدا نشد.");
    c.items = c.items.filter((i) => i.id !== id);
    if (c.featured && c.featured.songId === id) delete c.featured;
    await saveCatalog(env, c);
    await env.CAT.delete(`catalog/media/${item.file || id + ".mp3"}`);
    return say(env, chat, `حذف شد: ${item.artist} - ${item.title}`);
  }
  const f = msg.audio || (msg.document && /^audio\//.test(msg.document.mime_type || "") ? msg.document : null);
  if (!f) return say(env, chat, "فقط فایل صوتی قبول می‌کنم. /help");
  if (f.file_size && f.file_size > 20 * 1024 * 1024) return say(env, chat, "فایل بزرگ‌تر از ۲۰ مگابایت است؛ تلگرام اجازهٔ دریافتش را به ربات نمی‌دهد.");
  let artist = msg.audio && msg.audio.performer || "";
  let title = msg.audio && msg.audio.title || "";
  const cap = (msg.caption || "").trim();
  if (cap.includes(" - ")) [artist, title] = cap.split(" - ").map((s) => s.trim());
  if (!title) title = (f.file_name || "song").replace(/\.[^.]+$/, "");
  if (!artist) artist = "ناشناس";
  const ext = ((f.file_name || "").split(".").pop() || "mp3").toLowerCase().replace(/[^a-z0-9]/g, "") || "mp3";
  const c = await loadCatalog(env);
  let id = slug(`${artist}-${title}`);
  while (c.items.some((i) => i.id === id)) id += "-2";
  const info = await tg(env, "getFile", { file_id: f.file_id });
  if (!info.ok) return say(env, chat, "دریافت فایل از تلگرام نشد.");
  const audio = await (await fetch(`https://api.telegram.org/file/bot${env.TG_TOKEN}/${info.result.file_path}`)).arrayBuffer();
  const file = `${id}.${ext}`;
  await env.CAT.put(`catalog/media/${file}`, audio);
  const item = { id, title, artist, audioUrl: `media/${file}`, file, added: new Date().toISOString() };
  if (msg.audio && msg.audio.duration) item.durationSec = msg.audio.duration;
  c.items.push(item);
  await saveCatalog(env, c);
  return say(env, chat, `اضافه شد ✅\n${artist} - ${title}\nشناسه: ${id}`);
}
