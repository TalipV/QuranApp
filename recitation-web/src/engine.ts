/**
 * Gemeinsamer Kern von WebView-Brücke (main.ts) und Smoke-Test (smoke.ts):
 * Tilawa-Engine aufbauen und ihre Ereignisse in das Nachrichtenformat der App übersetzen.
 *
 * Die App (Kotlin) kennt weiterhin die Nachrichten aus der 0.x-Zeit:
 *   verse_match, verse_candidate, word_progress, correction_note
 * So bleibt die Android-Seite stabil, wenn Tilawa sich wieder ändert – angepasst wird nur hier.
 */
import {
  MODEL_REGISTRY,
  createEngine,
  createV6Verifier,
  loadReferenceIndex,
  ortBackend,
  type CheckerEvent,
  type Engine,
  type LoadedModel,
  type EngineEvent,
  type ModelTier,
  type OrtModule,
  type PhraseAsset,
  type PositionEvent,
  type ReferenceAssetV6,
  type SessionPolicy,
  type WordRef,
} from "@tilawa/core";

import modelConfig from "./model.json";
import { describeSite, type WordHolds } from "./site";

export type TierName = "lite";

/**
 * Mitgelieferte Modellstufen (src/model.json, von build.mjs als model-<stufe>.onnx abgelegt).
 * Tilawa v6 (npm 3.x) gibt es nur noch als „lite“ (25,7 MB) plus Pflicht-Prüfer (verifier.onnx, 13,7 MB).
 */
export const MODEL_TIERS = modelConfig.tiers as TierName[];
export const DEFAULT_TIER = modelConfig.default as TierName;

export function modelTier(name: TierName): ModelTier {
  const tier = MODEL_REGISTRY.tiers.find((t) => t.tier === name);
  if (!tier) throw new Error(`Tilawa-Modell „${name}“ fehlt in der Registry`);
  return tier;
}

export interface EngineInput {
  tier: TierName;
  ort: OrtModule;
  /** Nur zur Anzeige, z. B. "onnxruntime-web/wasm" */
  backendName: string;
  sessionOptions?: Record<string, unknown>;
  model: Uint8Array;
  /** Akustischer Prüfer von Tilawa v6 (verifier.onnx): bestätigt jeden Fehler, ohne ihn startet die Engine nicht. */
  verifier: Uint8Array;
  reference: ReferenceAssetV6;
  phrases: PhraseAsset;
}

export async function buildEngine(input: EngineInput): Promise<Engine> {
  const tier = modelTier(input.tier);
  const backend = await ortBackend(input.ort, input.model, input.backendName, input.sessionOptions);
  const verifierBackend = await ortBackend(input.ort, input.verifier, input.backendName, input.sessionOptions);
  const model = {
    manifest: tier.manifest,
    backend,
    supported: tier.supported,
    verifier: createV6Verifier(MODEL_REGISTRY.verifier.manifest, verifierBackend),
    gate: MODEL_REGISTRY.gate,
    shift10ms: tier.manifest.shift10ms,
  } as unknown as LoadedModel;
  return createEngine({
    reference: loadReferenceIndex(input.reference),
    phrases: input.phrases,
    model,
    info: { tier: tier.tier, backend: input.backendName, modelRelease: tier.version, modelSha256: tier.sha256 },
  });
}

/** Fehler werden bestätigt, sobald das nächste Wort beginnt (Standard wäre 2,5 s später). */
export const SESSION_POLICY: SessionPolicy = { confirm: { after: "next-word" } };

/** Gedächtnisfehler, die die Engine erkennt (filtert die Brücke nach Einstellung). */
export const MEMORIZATION_CLASSES = ["wrong_word", "omitted_word", "added_word", "skipped_passage"] as const;

/** Aussprache-/Tajwīd-Klassen des Aussprache-Modus (Tilawa v6). */
export const PRONUNCIATION_CLASSES = [
  "short_vowel", "long_vowel", "vowel_length", "missing_shadda", "madd_natural", "ghunna", "qalqalah", "tafkheem",
  "consonant_h_ha", "consonant_ain_hamza", "consonant_sad_sin", "consonant_dad_dal",
  "consonant_ta_ta", "consonant_qaf_kaf", "consonant_dhal_zay", "consonant_tha_sin",
  "consonant_zha_dhal", "consonant_kha_ha", "consonant_shin_sin", "consonant_other",
] as const;
export type PronunciationClass = (typeof PRONUNCIATION_CLASSES)[number];

/**
 * Richtlinie der Sitzung: mit gewählten Aussprache-Klassen (leer = Aussprache-Modus aus).
 * [confirmNextWord]: Fehler beim nächsten Wort bestätigen (QuranApp-Standard) oder nach Tilawas 2,5 s.
 */
export function sessionPolicy(pronunciation: readonly string[] = [], confirmNextWord = true): SessionPolicy {
  const classes = pronunciation.filter((c): c is PronunciationClass =>
    (PRONUNCIATION_CLASSES as readonly string[]).includes(c));
  const base: SessionPolicy = confirmNextWord ? SESSION_POLICY : {};
  return classes.length > 0 ? { ...base, pronunciation: { classes } } : base;
}

/** Hörausschnitt zu einem Fehler: so viele ms vor dem Wort … */
const CLIP_BEFORE_MS = 4_000;
/** … mindestens so lang … */
const CLIP_MIN_MS = 5_000;
/** … und bis so viele ms nach dem Ereignis (die Engine meldet etwa ein Wort später). */
const CLIP_AFTER_MS = 1_500;

/** Rücksprung: Hinweise zu den betroffenen Wörtern werden bis so viele ms (Sitzungsuhr) danach verworfen. */
const JUMP_GRACE_AFTER_MS = 2_000;

/** Unter dieser Sicherheit gilt eine Position noch nicht als erkannt. */
const MIN_LOCK_CONFIDENCE = 0.5;

/**
 * Tilawa 2.x bleibt „ambiguous“, solange eine ähnliche Stelle denkbar ist (z. B. 1:2 und 6:1
 * beginnen beide mit „al-ḥamdu li-llāh“), auch wenn der beste Treffer klar vorne liegt.
 * Dann zählt er wie „locked“: ab dieser Sicherheit und mit höchstens dieser Konkurrenz.
 */
const AMBIGUOUS_ACCEPT_CONFIDENCE = 0.8;
const AMBIGUOUS_MAX_RIVAL = 0.3;

/**
 * Eine neu erkannte Stelle zählt erst, wenn die Rezitation dort so viele Wörter fortlaufend
 * weitergeht. Grund: Einleitungen wie „aʿūḏu bi-llāhi …“ (passt zu 2:67) oder die Basmala
 * (passt zu 1:1, 27:30) werden sonst als Quranstelle genommen. Die eigentliche Rezitation geht
 * danach woanders weiter, die Scheintreffer werden also nie bestätigt.
 */
const CONFIRM_WORDS = 2;
/** So weit darf ein Positionsschritt springen und trotzdem als „fortlaufend“ gelten (Wörter). */
const MAX_STEP = 4;

/**
 * Ayat, die beim Rezitieren der Einleitung (aʿūḏu billāhi … / Basmala) als Treffer auftauchen,
 * weil sie dieselben Wörter enthalten. Sie werden nie als bloße Vermutung angezeigt; eine echte
 * Rezitation dieser Ayat wird trotzdem erkannt (über die normale Bestätigung).
 */
const INTRO_AYAHS = new Set([
  // aʿūḏu / istiʿāḏa
  "2:67", "7:200", "11:47", "12:23", "12:79", "16:98", "19:18", "23:97", "23:98", "40:27", "40:56", "41:36", "44:20",
  "113:1", "114:1",
  // Basmala
  "1:1", "27:30",
]);

const isIntro = (w: WordRef) => INTRO_AYAHS.has(`${w.surah}:${w.ayah}`);

/** Ein Wort der Referenz: Uthmani-Text, Lautschrift (v6-Inventar) und Tajwīd-Markierungen je Laut. */
interface RefWord { text: string; p: string; holds: WordHolds }

/** Wörter des Quran aus der Referenz (ref-v6, gepackt): Wortlaut je Aya und fortlaufende Wortnummer über alle Ayat. */
export class QuranWords {
  private readonly ayahs = new Map<string, { words: RefWord[]; first: number }>();

  constructor(reference: ReferenceAssetV6) {
    let index = 0;
    const dict = reference.dict ?? [];
    for (const [s, a, wis] of reference.packedAyahs ?? []) {
      const words = wis.map((wi): RefWord => {
        const rec = dict[wi] as unknown as string[];
        const p = rec[1] ?? "";
        return { text: rec[0], p, holds: { gem: rec[2] || "", nasal: rec[3] || "", madd: rec[4] || "", qalqalah: rec[5] || "", tafkheem: rec[6] || "" } };
      });
      this.ayahs.set(`${s}:${a}`, { words, first: index });
      index += words.length;
    }
  }

  private word(surah: number, ayah: number, word: number): RefWord | undefined {
    return this.ayahs.get(`${surah}:${ayah}`)?.words[word - 1];
  }

  /** Lautschrift des Wortes (1-basiertes [word]) wie in der Engine (Inventar tilawa-hafs-v6-45). */
  phonemes(surah: number, ayah: number, word: number): string {
    return this.word(surah, ayah, word)?.p ?? "";
  }

  /** Tajwīd-Markierungen je Laut des Wortes (Šadda, Ghunna, Madd, Qalqala, Tafḫīm). */
  holds(surah: number, ayah: number, word: number): WordHolds | undefined {
    return this.word(surah, ayah, word)?.holds;
  }

  words(surah: number, ayah: number): string[] | undefined {
    return this.ayahs.get(`${surah}:${ayah}`)?.words.map((w) => w.text);
  }

  /** Fortlaufende Nummer des Wortes (1-basiertes `word`), -1 wenn unbekannt. */
  index(w: WordRef): number {
    const a = this.ayahs.get(`${w.surah}:${w.ayah}`);
    return a ? a.first + w.word - 1 : -1;
  }
}

export type BridgeEvent = Record<string, unknown> & { type: string };

export interface Passage {
  surah: number;
  fromAyah: number;
  toAyah: number;
}

function before(a: WordRef, b: WordRef): boolean {
  if (a.surah !== b.surah) return a.surah < b.surah;
  if (a.ayah !== b.ayah) return a.ayah < b.ayah;
  return a.word < b.word;
}

/** Tilawa-Fehlerklasse → Fehlerart der App (Texte dazu in strings_tilawa.xml). */
const KIND: Record<string, string> = {
  wrong_word: "possible_substitution",
  omitted_word: "possible_omission",
  added_word: "possible_addition",
  skipped_passage: "possible_skipped_passage",
  // Aussprache-Klassen: „pron_<klasse>“
  ...Object.fromEntries(PRONUNCIATION_CLASSES.map((c) => [c, `pron_${c}`])),
};

/**
 * Übersetzt die Ereignisse einer Sitzung. Eine Instanz pro Sitzung.
 *
 * - Neue Stellen zählen erst nach [CONFIRM_WORDS] fortlaufenden Wörtern (siehe dort).
 * - Mit Passage (Korrekturmodus) zählen nur Stellen innerhalb der Passage.
 * - Fehler vor der ersten bestätigten Stelle werden verworfen: Wer nach einer Pause (oder mitten
 *   auf der Seite) einsetzt, hat die Wörter davor nicht „ausgelassen“.
 */
export class EventTranslator {
  private firstLock: WordRef | null = null;
  /** Fortlaufende Nummer des zuletzt bestätigten Wortes */
  private current: number | null = null;
  /** Neue Stelle, die noch bestätigt werden muss */
  private pending: { start: number; startWord: WordRef; last: number } | null = null;
  private lastWord: WordRef | null = null;
  private lastAyahKey: string | null = null;
  /** Gerade wird (vermutlich) die Einleitung rezitiert – einmal an die App melden. */
  private inIntro = false;
  private readonly reported = new Set<string>();
  /** Bestätigte Fehler, die vor der ersten bestätigten Stelle ankamen – werden danach geprüft. */
  private held: CheckerEvent[] = [];
  /** Zeit (Sitzungsuhr) des zuletzt übersetzten Positions-Ereignisses */
  private nowMs = 0;
  /**
   * Letzter Rücksprung: Wörter (fortlaufende Nummern), deren Hinweise bis [untilMs] verworfen werden – das
   * abgebrochene Wort (und das danach, falls schon angefangen) und das Wort, bei dem neu eingesetzt wurde.
   */
  private jump: { words: Set<number>; untilMs: number } | null = null;
  /** Wann (Sitzungsuhr) die Rezitation zuletzt bei einem Wort war (fortlaufende Nummer) – für den Hörausschnitt */
  private readonly wordMs = new Map<number, number>();

  /** Gemeldete Gedächtnisfehler-Klassen (Aussprache-Klassen filtert schon die Engine). */
  private readonly memorization: ReadonlySet<string>;

  constructor(
    private readonly quran: QuranWords,
    private readonly reportMistakes: boolean,
    private readonly passage: Passage | null = null,
    memorization: readonly string[] = MEMORIZATION_CLASSES,
  ) {
    this.memorization = new Set(memorization);
  }

  translate(event: EngineEvent): BridgeEvent[] {
    if (event.type === "position") return this.position(event);
    if (event.type === "checker") return this.checker(event);
    return [];
  }

  private inPassage(w: WordRef): boolean {
    const p = this.passage;
    return !p || (w.surah === p.surah && w.ayah >= p.fromAyah && w.ayah <= p.toAyah);
  }

  private position(e: PositionEvent): BridgeEvent[] {
    this.nowMs = e.timeMs;
    // Tilawa 3.2: Rezitation ist woanders (andere Sure, Stelle übersprungen), die Stelle wartet. `observed` springt dabei
    // oft ein Wort zurück; das ist keine Wiederholung (sonst: Hinweise verworfen, Fehler fälschlich „wird wiederholt“).
    if (e.away) return [];
    const best = e.observed[0];
    if (!best) return [];
    const rival = e.observed.slice(1).find((c) => !this.passage || this.inPassage(c.word));
    const clearLead = e.state === "ambiguous" && best.confidence >= AMBIGUOUS_ACCEPT_CONFIDENCE &&
      (rival?.confidence ?? 0) <= AMBIGUOUS_MAX_RIVAL;
    const locked = e.state === "locked" || clearLead;
    const continues = locked && this.inPassage(best.word) && this.isContinuation(best.word);
    const out: BridgeEvent[] = [];
    // Einleitung (aʿūḏu / Basmala): nichts vermuten, nur melden und auf die Rezitation warten
    if (this.current === null) {
      const intro = isIntro(best.word);
      if (intro && !this.inIntro) out.push({ type: "intro" });
      this.inIntro = intro;
    }
    if (!continues && (!locked || best.confidence < MIN_LOCK_CONFIDENCE || !this.inPassage(best.word))) {
      if (this.current === null && !this.inIntro && (e.state === "acquiring" || e.state === "ambiguous")) {
        const candidates = e.observed.filter((c) => this.inPassage(c.word) && !isIntro(c.word));
        if (candidates.length > 0) {
          out.push({
            type: "verse_candidate",
            stable: false,
            candidates: candidates.slice(0, 3).map((c, rank) => ({
              surah: c.word.surah, ayah: c.word.ayah, confidence: c.confidence, rank,
            })),
          });
        }
      }
      return out;
    }

    const w = best.word;
    const g = this.quran.index(w);
    if (g < 0) return out;

    // fortlaufend zur bestätigten Stelle (ein Wort zurück erlaubt: Wiederholung des letzten Wortes)
    if (this.current !== null && g >= this.current - 1 && g <= this.current + MAX_STEP) {
      return [...out, ...this.accept(w, g)];
    }
    // neue Stelle: erst nach ein paar fortlaufenden Wörtern bestätigen
    // Mit Passage (Korrekturmodus) schließt schon die Passage Einleitungen wie 2:67 / 1:1 aus.
    const confirmWords = this.passage ? 0 : CONFIRM_WORDS;
    const p = this.pending;
    if (p && g > p.last && g - p.last <= MAX_STEP) {
      p.last = g;
      if (g - p.start >= confirmWords) return [...out, ...this.accept(w, g, p.startWord)];
    } else if (!p || g !== p.last) {
      this.pending = { start: g, startWord: { ...w }, last: g };
      if (confirmWords === 0) return [...out, ...this.accept(w, g)];
    }
    return out;
  }

  /**
   * Setzt die bestätigte Stelle fort – dann zählt auch geringe Sicherheit (direkt nach einer
   * ausgelassenen Aya meldet Tilawa die Wörter unsicher). Im Korrekturmodus genügt auch die
   * noch offene Stelle, weil die Passage Einleitungen schon ausschließt.
   */
  private isContinuation(w: WordRef): boolean {
    const g = this.quran.index(w);
    if (g < 0) return false;
    if (this.current !== null && g >= this.current - 1 && g <= this.current + MAX_STEP) return true;
    const p = this.pending;
    return this.passage !== null && p !== null && g > p.last && g - p.last <= MAX_STEP;
  }

  /** [from]: Beginn einer gerade bestätigten neuen Stelle – ab dort gilt sie (rückwirkend). */
  private accept(w: WordRef, g: number, from?: WordRef): BridgeEvent[] {
    this.pending = null;
    this.onJumpBack(g, from ? this.quran.index(from) : g);
    this.current = g;
    this.wordMs.set(g, this.nowMs);
    if (!this.firstLock) this.firstLock = { ...(from ?? w) };
    const out: BridgeEvent[] = [];
    if (from && (from.surah !== w.surah || from.ayah !== w.ayah)) {
      // die Stelle begann schon in der Aya davor: diese zuerst melden (z. B. für „Stelle finden“)
      this.lastAyahKey = `${from.surah}:${from.ayah}`;
      out.push({ type: "verse_match", surah: from.surah, ayah: from.ayah });
    }
    const ayahKey = `${w.surah}:${w.ayah}`;
    if (ayahKey !== this.lastAyahKey) {
      this.lastAyahKey = ayahKey;
      out.push({ type: "verse_match", surah: w.surah, ayah: w.ayah });
    }
    const last = this.lastWord;
    if (!last || last.surah !== w.surah || last.ayah !== w.ayah || last.word !== w.word) {
      this.lastWord = { ...w };
      out.push({
        type: "word_progress",
        surah: w.surah,
        ayah: w.ayah,
        word_index: w.word - 1,
        total_words: this.quran.words(w.surah, w.ayah)?.length ?? 0,
      });
    }
    const held = this.held;
    this.held = [];
    for (const e of held) out.push(...this.checker(e));
    return out;
  }

  /**
   * QuranApp: Ausschnitt der Aufnahme zu einem Fehler bei Wort [g] (Ereigniszeit [eventMs]): ab einigen Sekunden vor
   * dem Wort (bzw. dem letzten davor gelesenen Wort, wenn es ausgelassen wurde) bis kurz nach dem Ereignis.
   * Lieber zu lang als zu kurz (Wunsch des Inhabers).
   */
  private clipFor(g: number, eventMs: number): { from: number; to: number } {
    let wordAt: number | undefined;
    for (let k = g; k >= g - 20 && wordAt === undefined; k--) {
      const t = this.wordMs.get(k);
      if (t !== undefined && t <= eventMs + 500) wordAt = t;
    }
    const anchor = Math.min(wordAt ?? eventMs, eventMs);
    const from = Math.max(0, anchor - CLIP_BEFORE_MS);
    return { from, to: Math.max(eventMs, from + CLIP_MIN_MS) + CLIP_AFTER_MS };
  }

  /**
   * QuranApp: Rücksprung (z. B. nach einem bemerkten Fehler zu einer früheren Stelle zurück). Das abgebrochene Wort
   * und das erste Wort nach dem Neueinsatz bewertet die Engine danach oft als falsch ausgesprochen (geprüft mit
   * zusammengeschnittenen Aufnahmen; diese Hinweise kamen alle erst nach dem Sprung an): Hinweise dazu, die bis kurz
   * nach dem Sprung eintreffen, werden verworfen. Schon vorher gemeldete bleiben (das kann der Fehler sein, wegen dem
   * zurückgegangen wird); ob der neue Versuch stimmt, zeigt die App an.
   */
  private onJumpBack(g: number, target: number): void {
    const current = this.current;
    // auch ein Wort zurück zählt (Wort abgebrochen und neu angesetzt; oft meldet die Engine den Neueinsatz so)
    if (current === null || g >= current) return;
    this.jump = { words: new Set([current, current + 1, target]), untilMs: this.nowMs + JUMP_GRACE_AFTER_MS };
  }

  private checker(e: CheckerEvent): BridgeEvent[] {
    if (!this.reportMistakes || e.state !== "confirmed" || this.reported.has(e.id)) return [];
    const kind = KIND[e.errorClass];
    if (!kind) return [];
    if ((MEMORIZATION_CLASSES as readonly string[]).includes(e.errorClass) && !this.memorization.has(e.errorClass)) {
      return [];
    }
    if (!this.firstLock) {
      if (this.held.length < 20) this.held.push(e);
      return [];
    }
    if (before(e.location, this.firstLock) || !this.inPassage(e.location)) return [];
    const g = this.quran.index(e.location);
    const jump = this.jump;
    if (jump && e.timeMs <= jump.untilMs && jump.words.has(g)) return [];
    this.reported.add(e.id);
    const { surah, ayah, word } = e.location;
    const clip = this.clipFor(g, e.timeMs);
    const wordText = this.quran.words(surah, ayah)?.[word - 1] ?? "";
    // Aussprache-Fehler: welcher Buchstabe (z. B. „2. Rā (ر)“, „zu hell gesprochen“), zum Einfärben im Wort
    const site = kind.startsWith("pron_")
      ? describeSite(
        e.errorClass,
        this.quran.phonemes(surah, ayah, word),
        wordText,
        this.quran.holds(surah, ayah, word),
        e.expected ?? "",
        e.observed ?? "",
      )
      : null;
    // Madd mit gemessener Länge, falls die Engine sie liefert (Tilawa 2.5; v6 meldet nur „zu kurz“)
    const madd = (e as CheckerEvent & { madd?: MaddInfo }).madd;
    if (site && madd) site.detail = maddDetail(madd);
    const note: BridgeEvent = {
      type: "correction_note",
      issue: {
        surah,
        ayah,
        word: Math.max(0, word - 1),
        words: 1,
        kind,
        word_text: wordText,
        ...(site ? {
          site_letter: site.letterText,
          site_detail: site.detail,
          site_hl_start: site.hlStart,
          site_hl_end: site.hlEnd,
        } : {}),
        // bei Aussprache-Fehlern: erwartete und gehörte Laute (Tilawa-Lautschrift)
        expected: e.expected ?? "",
        observed: e.observed ?? "",
        source: "tilawa",
        // Hörausschnitt in der Aufnahme dieser Sitzung (ms ab ihrem Beginn), siehe clipFor
        audio_from_ms: clip.from,
        audio_to_ms: clip.to,
      },
    };
    return [note];
  }
}

interface MaddInfo { held: number; expected: { min: number; max: number }; direction: "short" | "long"; rule: string }

const MADD_RULES: Record<string, string> = {
  muttasil: "Muttaṣil", muttasil_waqf: "Muttaṣil", lazim: "Lāzim", aarid: "ʿĀriḍ", munfasil: "Munfaṣil",
  leen: "Līn", tabii: "Ṭabīʿī",
};

export function maddDetail(m: MaddInfo): string {
  const rule = MADD_RULES[m.rule] ? `Madd ${MADD_RULES[m.rule]}` : "Madd";
  const range = m.expected.min === m.expected.max ? `${m.expected.min}` : `${m.expected.min}–${m.expected.max}`;
  // Auf ganze Ḥarakāt gerundet ergäbe z. B. 1,6 → „2 statt 2–6“; deshalb eine Nachkommastelle
  const held = Math.max(0.5, m.held).toFixed(1).replace(".", ",").replace(/,0$/, "");
  return `${rule} zu ${m.direction === "long" ? "lang" : "kurz"}: ca. ${held} statt ${range} Ḥarakāt`;
}
