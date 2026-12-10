// Descarga decks de torneos de Commander desde TopDeck.gg y los guarda en la base.
// Usa el secreto TOPDECK_API_KEY. No pide ni guarda nombres de jugadores.

type Card = { k: string; n: string; q: number };
type Standing = { decklist?: unknown; deckObj?: unknown; wins?: number; losses?: number; draws?: number };
type Tournament = { TID?: string; tournamentName?: string; startDate?: number; standings?: Standing[] };

const FORMATS = ["EDH", "Casual EDH"];

// Misma normalización que usa la app.
export const key = (n: string) =>
  n.normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase().replace(/[’‘`]/g, "'")
    .split(/\s+\/{1,2}\s+/)[0].replace(/\s+/g, " ").trim();

function add(map: Map<string, Card>, name: string, qty: number) {
  const n = name.trim(), k = key(n);
  if (!k || n.length > 150 || !(qty > 0 && qty < 100)) return;
  const old = map.get(k);
  if (old) old.q += qty;
  else map.set(k, { k, n, q: qty });
}

function fromObject(o: unknown) {
  const cmd = new Map<string, Card>(), main = new Map<string, Card>();
  if (!o || typeof o !== "object") return { cmd, main };
  for (const [section, cards] of Object.entries(o)) {
    const target = /^commander/i.test(section) ? cmd : /^main/i.test(section) ? main : null;
    if (!target || !cards || typeof cards !== "object") continue;
    for (const [name, v] of Object.entries(cards)) {
      const q = typeof v === "number" ? v : Number((v as { count?: number })?.count ?? 1);
      add(target, name, q);
    }
  }
  return { cmd, main };
}

function fromText(t: unknown) {
  const cmd = new Map<string, Card>(), main = new Map<string, Card>();
  if (typeof t !== "string" || /^\s*https?:/i.test(t)) return { cmd, main };
  let target: Map<string, Card> | null = null;
  for (const raw of t.replace(/\\n/g, "\n").split(/\r?\n/)) {
    const line = raw.trim(), h = line.match(/^~~\s*(.+?)\s*~~$/);
    if (h) {
      target = /^commander/i.test(h[1]) ? cmd : /^main/i.test(h[1]) ? main : null;
      continue;
    }
    const m = line.match(/^(\d+)x?\s+(.+?)(?:\s+\([A-Za-z0-9_]{2,8}\).*)?$/);
    if (m && target) add(target, m[2], Number(m[1]));
  }
  return { cmd, main };
}

export function toRows(list: Tournament[], format: string) {
  const rows = [];
  for (const t of list) {
    if (!t.TID || !t.startDate || !Array.isArray(t.standings)) continue;
    for (const [i, s] of t.standings.entries()) {
      let d = fromObject(s.deckObj);
      if (!d.cmd.size || !d.main.size) d = fromText(s.decklist);
      for (const k of d.cmd.keys()) d.main.delete(k);
      const total = [...d.cmd.values(), ...d.main.values()].reduce((a, c) => a + c.q, 0);
      if (d.cmd.size < 1 || d.cmd.size > 2 || total < 98 || total > 101) continue; // lista incompleta
      rows.push({
        id: `${t.TID}~${i}`, tid: t.TID, event: String(t.tournamentName ?? "Torneo").slice(0, 200),
        date: new Date(t.startDate * 1000).toISOString().slice(0, 10), format, players: t.standings.length,
        commanders: [...d.cmd.values()], cards: [...d.main.values()],
        wins: s.wins ?? 0, losses: s.losses ?? 0, draws: s.draws ?? 0,
      });
    }
  }
  return rows;
}

function dbKey() {
  try {
    const k = JSON.parse(Deno.env.get("SUPABASE_SECRET_KEYS") ?? "{}").default;
    if (k) return k as string;
  } catch { /* proyecto con claves anteriores */ }
  return Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
}

async function rpc(name: string, body: unknown) {
  const k = dbKey();
  const headers: Record<string, string> = { "Content-Type": "application/json", apikey: k };
  if (!k.startsWith("sb_")) headers.Authorization = `Bearer ${k}`;
  const r = await fetch(`${Deno.env.get("SUPABASE_URL")}/rest/v1/rpc/${name}`, { method: "POST", headers, body: JSON.stringify(body) });
  const text = await r.text();
  if (!r.ok) throw new Error(`Base de datos, ${name}: ${r.status} ${text.slice(0, 150)}`);
  return text ? JSON.parse(text) : null;
}

export async function handler(_req: Request): Promise<Response> {
  const apiKey = Deno.env.get("TOPDECK_API_KEY")?.trim();
  if (!apiKey) return Response.json({ ok: false, error: "Falta el secreto TOPDECK_API_KEY" }, { status: 500 });
  let job: { kind: string; from: number; to: number } | null = null;
  try {
    job = await rpc("claim_sync", {});
    if (!job) return Response.json({ ok: true, message: "Nada pendiente por ahora" });
    let saved = 0;
    for (const format of FORMATS) {
      const r = await fetch("https://topdeck.gg/api/v2/tournaments", {
        method: "POST",
        headers: { Authorization: apiKey, "Content-Type": "application/json" },
        body: JSON.stringify({ game: "Magic: The Gathering", format, start: job.from, end: job.to, participantMin: 16, columns: ["decklist", "wins", "draws", "losses"] }),
      });
      // 404: sin torneos en esas fechas
      if (!r.ok && r.status !== 404) throw new Error(`TopDeck respondió ${r.status}`);
      const list = r.ok ? await r.json() : [];
      if (!Array.isArray(list)) throw new Error("TopDeck respondió en un formato inesperado");
      // Un torneo completo siempre va en el mismo lote.
      let batch: Tournament[] = [], n = 0;
      const flush = async () => {
        const rows = toRows(batch, format);
        if (rows.length) saved += await rpc("ingest_decks", { p: rows });
        batch = []; n = 0;
      };
      for (const t of list as Tournament[]) {
        batch.push(t); n += t.standings?.length ?? 0;
        if (n >= 250) await flush();
      }
      await flush();
    }
    await rpc("finish_sync", { p_kind: job.kind, p_from: job.from, p_to: job.to });
    const day = (s: number) => new Date(s * 1000).toISOString().slice(0, 10);
    return Response.json({ ok: true, decks: saved, from: day(job.from), to: day(job.to) });
  } catch (e) {
    const msg = e instanceof Error ? e.message : "Error desconocido";
    console.error(msg);
    if (job) await rpc("finish_sync", { p_kind: job.kind, p_from: job.from, p_to: job.to, p_error: msg }).catch(() => {});
    return Response.json({ ok: false, error: "No se pudo actualizar. Revisa los registros de la función." }, { status: 502 });
  }
}

if (import.meta.main) Deno.serve(handler);
