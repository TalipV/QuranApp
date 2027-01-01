/**
 * Regressionstests der Erkennung (`npm run regress`, nicht im CI: dauert einige Minuten).
 *
 * Zweck: Beim Wechsel auf eine neue Tilawa-Generation (z. B. v6) prüfen, ob alles, was die App heute kann, weiter
 * funktioniert – unabhängig vom Innenleben der Engine. Die Tests arbeiten nur mit echter Rezitation (everyayah.com),
 * am Audio vorgenommenen Fehlern und den Ereignissen, die die Brücke an die App schickt.
 *
 * 1. Gekürzter Madd Muttaṣil (2:20, Wort 6 أَضَآءَ, aus der Aufnahme herausgeschnitten bis auf ~2 Ḥarakāt):
 *    wird als Aussprache-Fehler gemeldet, mit Buchstabe und Madd-Art (und Länge, falls die Engine sie misst).
 * 2. Unveränderte Aufnahme 2:20: kein Madd-Hinweis.
 * 3. Korrekte Rezitation 2:19–23 im Korrekturmodus mit allen Aussprache-Regeln: keine Gedächtnisfehler,
 *    höchstens wenige Aussprache-Hinweise (Fehlalarm-Rate je 1.000 Wörter wird ausgegeben).
 * 4. Meldezeitpunkt „nach 2,5 s“ läuft ohne Fehler.
 * 5. Rücksprung mitten im Wort: keine Hinweise zum abgebrochenen Wort und zum Neueinsatz; echter Fehler davor bleibt.
 *
 * Stand vor Tilawa v6 (npm 2.5.1, v3-Modelle + v5-Wortprüfer, eigene Patches), zum Vergleich:
 *   Muttaṣil gekürzt: lite 2/2, full 2/2 gemeldet (nur mit dem Madd-Patch), Original ohne Hinweis;
 *   Fehlalarme 2:19–23 mit Wortprüfer: Husary 0/0, Minshawy lite 2, full 1 (ohne Wortprüfer überall 0);
 *   Rechenzeit Server für 208 s (Husary): lite 16–19 s, full 21–23 s.
 * Tilawa v6 (npm 3.0.0, Lite + Prüfer), erster Lauf: Muttaṣil gekürzt Husary gemeldet, Alafasy nicht;
 *   Fehlalarme 2:19–23: Husary 2, Minshawy 2 (alle Idġām über die Wortgrenze); 208 s in 25 s.
 * Tilawa 3.1.0 (gleiche Modelle): Muttaṣil wie 3.0 (Husary ja, Alafasy nein); Fehlalarme 2:19–23: 0 / 0;
 *   208 s in 13 s. Rücksprung-Fall mit Muttaṣil auf ~2 Ḥarakāt gekürzt (vorher nur um 0,4 s, das war noch korrekt).
 * Tilawa 3.2.0 (gleiche Modelle): Ergebnisse wie 3.1.0. Neu: Abschweifen (Stelle wartet, siehe Test 6).
 *
 * Alles für jede mitgelieferte Modellstufe (src/model.json). Am Ende eine Übersicht; Exit-Code 1 bei Fehlschlägen.
 * Lokal hinter dem Agent-Proxy: NODE_USE_ENV_PROXY=1 npm run regress
 */
import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import * as ort from "onnxruntime-node";
import type { Engine, ReferenceAssetV6, TilawaSession } from "@tilawa/core";
import phrases from "@tilawa/core/assets/phrases-v1.json";
import {
  EventTranslator,
  MEMORIZATION_CLASSES,
  MODEL_TIERS,
  PRONUNCIATION_CLASSES,
  QuranWords,
  buildEngine,
  sessionPolicy,
  type BridgeEvent,
  type Passage,
} from "./engine";

const assets = join(dirname(fileURLToPath(import.meta.url)), "..", "..", "app", "src", "main", "assets", "recitation");
const reference = JSON.parse(readFileSync(join(assets, "reference.json"), "utf8")) as ReferenceAssetV6;
const words = new QuranWords(reference);

let failures = 0;
const summary: string[] = [];
function check(ok: boolean, what: string): void {
  console.log(`${ok ? "OK  " : "FAIL"} ${what}`);
  if (!ok) failures++;
}
function info(what: string): void {
  console.log(`INFO ${what}`);
  summary.push(what);
}

/**
 * Muttaṣil in 2:20 (أَضَآءَ): Spanne in der everyayah-Aufnahme und Länge eines natürlichen Madd (2 Ḥarakāt) des
 * Rezitators, gemessen mit Tilawa 2.5.1 (v3). Herausgeschnitten wird die Mitte, übrig bleibt ~ein natürlicher Madd.
 */
const MUTTASIL_2_20 = [
  { reciter: "Husary_128kbps", fromMs: 10_800, toMs: 12_320, tabiiMs: 400 },
  { reciter: "Alafasy_128kbps", fromMs: 6_520, toMs: 8_280, tabiiMs: 240 },
];

async function load(reciter: string, files: string[]): Promise<Float32Array> {
  const parts: Float32Array[] = [];
  for (const f of files) {
    const res = await fetch(`https://everyayah.com/data/${reciter}/${f}.mp3`);
    if (!res.ok) throw new Error(`${reciter}/${f}: HTTP ${res.status}`);
    const pcm = execFileSync("ffmpeg", ["-loglevel", "error", "-i", "pipe:0", "-f", "f32le", "-ac", "1", "-ar", "16000", "pipe:1"],
      { input: Buffer.from(await res.arrayBuffer()), maxBuffer: 1 << 27 });
    parts.push(new Float32Array(pcm.buffer, pcm.byteOffset, pcm.byteLength / 4).slice());
  }
  const out = new Float32Array(parts.reduce((n, p) => n + p.length, 0));
  let at = 0;
  for (const p of parts) { out.set(p, at); at += p.length; }
  return out;
}

function cut(audio: Float32Array, fromMs: number, toMs: number): Float32Array {
  const a = Math.round(fromMs * 16), b = Math.round(toMs * 16);
  const out = new Float32Array(audio.length - (b - a));
  out.set(audio.subarray(0, a));
  out.set(audio.subarray(b), a);
  return out;
}

interface Options { confirmNextWord?: boolean }

/** Eine Sitzung wie in der App (Korrekturmodus, alle Gedächtnis- und Aussprache-Klassen, Schalter wie [opts]). */
async function recite(engine: Engine, passage: Passage, audio: Float32Array, opts: Options = {}) {
  return notesOf(await reciteEvents(engine, passage, audio, opts));
}

const notesOf = (events: BridgeEvent[]) =>
  events.flatMap((e) => (e.type === "correction_note" ? [(e as { issue: Record<string, unknown> }).issue] : []));

async function reciteEvents(engine: Engine, passage: Passage, audio: Float32Array, opts: Options = {}): Promise<BridgeEvent[]> {
  const session: TilawaSession = engine.startMemorization(passage, sessionPolicy([...PRONUNCIATION_CLASSES], opts.confirmNextWord !== false));
  const translator = new EventTranslator(words, true, passage, MEMORIZATION_CLASSES);
  const events: BridgeEvent[] = [];
  session.subscribe((e) => events.push(...translator.translate(e)));
  for (let i = 0; i < audio.length; i += 4_800) await session.pushAudio(audio.subarray(i, i + 4_800), 16_000);
  await session.end();
  return events;
}

const describe = (n: Record<string, unknown>) =>
  `${n.kind} ${n.ayah}:${Number(n.word) + 1} ${n.word_text ?? ""}${n.site_letter ? ` | ${n.site_letter} | ${n.site_detail}` : ""}`;

const ayahs2_20 = ["002020"];
const ayahs2_19_23 = ["002019", "002020", "002021", "002022", "002023"];
const passage2_20: Passage = { surah: 2, fromAyah: 20, toAyah: 22 };
const passage2_19: Passage = { surah: 2, fromAyah: 19, toAyah: 30 };
const wordCount2_19_23 = [19, 20, 21, 22, 23].reduce((n, a) => n + (words.words(2, a)?.length ?? 0), 0);

const audio = new Map<string, Float32Array>();
for (const m of MUTTASIL_2_20) audio.set(`${m.reciter}/2:20`, await load(m.reciter, ayahs2_20));
for (const r of ["Husary_128kbps", "Minshawy_Murattal_128kbps"]) audio.set(`${r}/2:19-23`, await load(r, ayahs2_19_23));
audio.set("Husary_128kbps/2:19", await load("Husary_128kbps", ["002019"]));
audio.set("Husary_128kbps/2:21-22", await load("Husary_128kbps", ["002021", "002022"]));
audio.set("Husary_128kbps/112:1-2", await load("Husary_128kbps", ["112001", "112002"]));

for (const tier of MODEL_TIERS) {
  const engine = await buildEngine({
    tier, ort: ort as never, backendName: "onnxruntime-node",
    model: new Uint8Array(readFileSync(join(assets, `model-${tier}.onnx`))),
    verifier: new Uint8Array(readFileSync(join(assets, "verifier.onnx"))),
    reference, phrases,
  });
  console.log(`\n=== Modell ${tier}: ${engine.capabilities.modelVersion}`);

  // 1./2. Madd Muttaṣil
  for (const m of MUTTASIL_2_20) {
    const original = audio.get(`${m.reciter}/2:20`)!;
    const keep = m.tabiiMs / 2;
    const shortened = cut(original, m.fromMs + keep, m.toMs - keep);
    const isMadd = (n: Record<string, unknown>) => n.kind === "pron_madd_natural" && n.ayah === 20 && Number(n.word) + 1 === 6;

    const withPatch = await recite(engine, passage2_20, shortened);
    const hit = withPatch.find(isMadd);
    console.log(`  ${m.reciter} gekürzt:`, withPatch.map(describe).join(" ; ") || "-");
    check(hit !== undefined, `[${tier}] ${m.reciter}: gekürzter Muttaṣil 2:20 wird gemeldet`);
    check(Boolean(hit?.site_letter), `[${tier}] ${m.reciter}: Hinweis nennt den Buchstaben (${hit?.site_letter ?? "-"})`);
    check(/Muttaṣil/.test(String(hit?.site_detail ?? "")), `[${tier}] ${m.reciter}: Hinweis nennt die Madd-Art (${hit?.site_detail ?? "-"})`);
    info(`[${tier}] ${m.reciter}: gekürzter Muttaṣil ${hit ? "gemeldet" : "NICHT gemeldet"}`);

    const clean = await recite(engine, passage2_20, original);
    check(!clean.some((n) => n.kind === "pron_madd_natural"), `[${tier}] ${m.reciter}: unveränderte 2:20 ohne Madd-Hinweis (${clean.map(describe).join(" ; ") || "keine Hinweise"})`);
  }

  // 3. Fehlalarme bei korrekter Rezitation
  for (const reciter of ["Husary_128kbps", "Minshawy_Murattal_128kbps"]) {
    const a = audio.get(`${reciter}/2:19-23`)!;
    {
      const t0 = Date.now();
      const notes = await recite(engine, passage2_19, a);
      const secs = (Date.now() - t0) / 1000;
      const memo = notes.filter((n) => !String(n.kind).startsWith("pron_"));
      const pron = notes.filter((n) => String(n.kind).startsWith("pron_"));
      const label = `[${tier}] ${reciter} 2:19–23 (${wordCount2_19_23} Wörter, ${(a.length / 16000).toFixed(0)} s in ${secs.toFixed(0)} s)`;
      console.log(`  ${label}:`, notes.map(describe).join(" ; ") || "keine Hinweise");
      check(memo.length === 0, `${label}: keine Gedächtnisfehler`);
      check(pron.length <= 3, `${label}: höchstens 3 Aussprache-Hinweise (${pron.length})`);
      info(`${label}: ${(pron.length * 1000 / wordCount2_19_23).toFixed(1)} Aussprache-Fehlalarme je 1.000 Wörter`);
    }
  }

  // 5. Rücksprung (Husary, Aussprache an): Abbruch mitten im Wort und Neueinsatz früher → keine Hinweise zum
  //    abgebrochenen Wort oder zum Wort des Neueinsatzes; ein echter Fehler vor dem Sprung bleibt gemeldet.
  {
    const a19 = audio.get("Husary_128kbps/2:19")!;
    const a20 = audio.get("Husary_128kbps/2:20")!;
    const ms = (x: Float32Array, f: number, t: number) => x.subarray(Math.round(f * 16), Math.round(t * 16));
    const cat = (ps: Float32Array[]) => { const o = new Float32Array(ps.reduce((n, p) => n + p.length, 0)); let i = 0; for (const p of ps) { o.set(p, i); i += p.length; } return o; };
    const sil = new Float32Array(16_000);
    const at = (n: Record<string, unknown>[], ayah: number, word: number) => n.filter((x) => x.ayah === ayah && Number(x.word) + 1 === word);
    const p = { surah: 2, fromAyah: 19, toAyah: 30 };
    const j1 = await recite(engine, p, cat([a19, ms(a20, 0, 11_300), sil, a20]));
    check(at(j1, 20, 6).length === 0 && at(j1, 20, 1).length === 0, `[${tier}] Abbruch in 2:20 Wort 6, zurück zum Aya-Anfang: keine Hinweise zu Wort 6/1 (${j1.filter((n) => n.ayah === 20).map(describe).join(" ; ") || "keine"})`);
    const j2 = await recite(engine, p, cat([a19, ms(a20, 0, 19_000), ms(a20, 14_000, a20.length / 16)]));
    check(at(j2, 20, 11).length === 0, `[${tier}] Abbruch in 2:20 Wort 11, zurück zu Wort 8: kein Hinweis zu Wort 11 (${j2.filter((n) => n.ayah === 20).map(describe).join(" ; ") || "keine"})`);
    const real = await recite(engine, p, cat([a19, ms(a20, 0, 11_000), ms(a20, 12_120, 14_800), sil, a20]));
    check(at(real, 20, 6).length > 0, `[${tier}] Muttaṣil gekürzt, dann zurück: Fehler an Wort 6 bleibt gemeldet (${at(real, 20, 6).map(describe).join(" ; ") || "keiner"})`);
  }

  // 6. Abschweifen: Die Stelle wartet (nie zurück, nicht an der fremden Stelle), Ausgelassenes wird gemeldet.
  {
    const a = (k: string) => audio.get(`Husary_128kbps/${k}`)!;
    const cat = (ps: Float32Array[]) => { const o = new Float32Array(ps.reduce((n, p) => n + p.length, 0)); let i = 0; for (const p of ps) { o.set(p, i); i += p.length; } return o; };
    const sil = new Float32Array(16_000);
    const p = { surah: 2, fromAyah: 19, toAyah: 30 };
    const places = (events: BridgeEvent[]) => events.flatMap((e) => {
      const w = e as unknown as { type: string; surah: number; ayah: number; word_index: number };
      return w.type === "word_progress" ? [{ surah: w.surah, at: w.ayah * 1000 + w.word_index }] : [];
    });
    const back = places(await reciteEvents(engine, p, cat([a("2:19"), sil, a("112:1-2"), sil, a("2:20")])));
    check(back.every((w, i) => w.surah === 2 && (i === 0 || w.at >= back[i - 1]!.at)), `[${tier}] 2:19, 112:1–2, 2:20: Stelle springt nie zurück oder in die fremde Sure`);
    check((back.at(-1)?.at ?? 0) >= 20_020, `[${tier}] 2:19, 112:1–2, 2:20: nach der Rückkehr geht es weiter (bis ${back.at(-1)?.at})`);
    const skipped = await reciteEvents(engine, p, cat([a("2:19"), sil, a("2:21-22")]));
    check(notesOf(skipped).some((n) => n.kind === "possible_skipped_passage" && n.ayah === 20), `[${tier}] 2:20 ausgelassen: wird gemeldet (${notesOf(skipped).map(describe).join(" ; ") || "keine"})`);
    check(places(skipped).every((w) => w.at < 21_000), `[${tier}] 2:20 ausgelassen: Stelle wartet davor`);
  }

  // 4. Meldezeitpunkt „nach 2,5 s“ (Tilawa-Standard) läuft ebenfalls fehlerfrei
  const delayed = await recite(engine, passage2_20, audio.get("Husary_128kbps/2:20")!, { confirmNextWord: false });
  check(!delayed.some((n) => !String(n.kind).startsWith("pron_")), `[${tier}] Meldezeitpunkt 2,5 s: korrekte 2:20 ohne Gedächtnisfehler`);
}

console.log("\n=== Übersicht");
for (const s of summary) console.log(`  ${s}`);
console.log(failures === 0 ? "\nRegressionstest bestanden" : `\nRegressionstest: ${failures} Fehlschlag/Fehlschläge`);
process.exit(failures === 0 ? 0 : 1);
