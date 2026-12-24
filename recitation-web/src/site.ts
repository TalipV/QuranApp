/**
 * QuranApp: Welcher Buchstabe ist bei einem Aussprache-Fehler gemeint?
 *
 * Tilawa v6 beschreibt Wörter im Inventar `tilawa-hafs-v6-45`: Konsonanten als arabische Buchstaben (dazu ɫ = dunkles
 * Lām, ʀ = dunkles Rā, ŋ/ɱ = verborgenes Nūn/Mīm, Q T B J D = Qalqala-Buchstaben), kurze Vokale a/i/u, lange ā/ī/ū.
 * Die Referenz markiert je Laut Šadda, Ghunna, Madd, Qalqala und Tafḫīm. Ein Fehler-Ereignis nennt nur das Wort;
 * die Stelle im Wort bestimmen wir aus diesen Markierungen (Šadda, Ghunna, Madd) bzw. aus dem Unterschied zwischen
 * erwarteter und gehörter Lautfolge (Vokale, Konsonanten). Dann zählen wir, der wievielte dieser Art im Wort er ist,
 * und suchen ihn im Uthmani-Schriftbild, damit die App ihn einfärben kann.
 */

/** Markierungen je Laut eines Wortes aus der Referenz (leer = keine); Ziffern laut `holds_schema` von ref-v6. */
export interface WordHolds {
  /** 1 = verdoppelt (Šadda) */
  gem: string;
  /** 1 = Ghunna zwei Ḥarakāt */
  nasal: string;
  /** 1 Ṭabīʿī, 2 Munfaṣil, 3 Muttaṣil, 4 Lāzim, 5 ʿĀriḍ, 6 Līn, 7 Muttaṣil bei Waqf */
  madd: string;
  /** 1 Qalqala Ṣuġrā, 2 Kubrā */
  qalqalah: string;
  /** 0 hell, 1 leicht dunkel, 2 dunkel */
  tafkheem: string;
}

/** Laut → Grundbuchstabe (für Name, Zählung und Suche im Schriftbild). */
const BASE: Record<string, string> = {
  "ɫ": "ل", "ʀ": "ر", "ŋ": "ن", "ɱ": "م", "Q": "ق", "T": "ط", "B": "ب", "J": "ج", "D": "د",
};
const base = (p: string) => BASE[p] ?? p;

const LETTER_NAMES: Record<string, string> = {
  "ء": "Hamza", "ب": "Bā", "ت": "Tā", "ث": "Ṯā", "ج": "Ǧīm", "ح": "Ḥā", "خ": "Ḫā", "د": "Dāl", "ذ": "Ḏāl",
  "ر": "Rā", "ز": "Zāy", "س": "Sīn", "ش": "Šīn", "ص": "Ṣād", "ض": "Ḍād", "ط": "Ṭā", "ظ": "Ẓā", "ع": "ʿAin",
  "غ": "Ġain", "ف": "Fā", "ق": "Qāf", "ك": "Kāf", "ل": "Lām", "م": "Mīm", "ن": "Nūn", "ه": "Hā", "و": "Wāw",
  "ي": "Yā", "ā": "langes ā", "ī": "langes ī", "ū": "langes ū",
};

const VOWEL_NAMES: Record<string, string> = { a: "Fatḥa", i: "Kasra", u: "Ḍamma", "ā": "langes ā", "ī": "langes ī", "ū": "langes ū" };

/** Zeichen im Uthmani-Text, die für einen (Grund-)Laut stehen können. */
const SCRIPT_FORMS: Record<string, string> = {
  "ء": "ءأإؤئٔ", "ت": "تة", "ه": "هة", "ي": "يى", "ā": "اآىـ", "ī": "يى", "ū": "و",
};

/** Madd-Art (Ziffer der Referenz) → Name und erlaubte Länge in Ḥarakāt (Ḥafṣ ʿan ʿĀṣim, Ṭayyiba-Weg wie Tilawa). */
const MADD_KINDS: Record<string, { name: string; range: string }> = {
  "1": { name: "Madd Ṭabīʿī", range: "2" },
  "2": { name: "Madd Munfaṣil", range: "4–5" },
  "3": { name: "Madd Muttaṣil", range: "4–5" },
  "4": { name: "Madd Lāzim", range: "6" },
  "5": { name: "Madd ʿĀriḍ", range: "2–6" },
  "6": { name: "Madd Līn", range: "2–6" },
  "7": { name: "Madd Muttaṣil", range: "4–6" },
};

const isShortVowel = (p: string) => p === "a" || p === "i" || p === "u";

export interface SiteInfo {
  /** Laut (Lautschrift-Zeichen) an der Fehlerstelle */
  letter: string;
  /** z. B. „2. Rā (ر)“ oder „Rā (ر)“ */
  letterText: string;
  /** z. B. „zu hell gesprochen (Tafkhīm fehlt)“ */
  detail: string;
  /** Bereich des Buchstabens (mit Vokalzeichen) im Uthmani-Wort, zum Einfärben; -1 = nicht gefunden */
  hlStart: number;
  hlEnd: number;
}

/** Wievielter Laut mit diesem Grundbuchstaben bis [pos] und wie viele insgesamt. */
function ordinalOf(phonemes: string, pos: number): { ordinal: number; count: number } {
  const target = base(phonemes[pos]);
  let ordinal = 0;
  let count = 0;
  for (let i = 0; i < phonemes.length; i++) {
    if (base(phonemes[i]) !== target) continue;
    count++;
    if (i <= pos) ordinal = count;
  }
  return { ordinal, count };
}

/** Bereich des [ordinal]-ten Buchstabens für [phoneme] im Uthmani-Wort (mit folgenden Vokal-/Lesezeichen). */
function locateInScript(word: string, phoneme: string, ordinal: number): [number, number] {
  const b = base(phoneme);
  const forms = SCRIPT_FORMS[b] ?? b;
  let seen = 0;
  for (let i = 0; i < word.length; i++) {
    if (!forms.includes(word[i])) continue;
    let end = i + 1;
    while (end < word.length && /\p{Mn}/u.test(word[end])) end++;
    seen++;
    if (seen === ordinal) return [i, end];
    i = end - 1;
  }
  return [-1, -1];
}

/** Die Lautposition des nächsten Konsonanten vor [pos] (für Vokalfehler: „Kasra auf dem Rā“). */
function consonantBefore(phonemes: string, pos: number): number {
  for (let i = pos - 1; i >= 0; i--) if (!isShortVowel(phonemes[i]) && !(phonemes[i] in VOWEL_NAMES)) return i;
  return -1;
}

function letterLabel(phonemes: string, pos: number): string {
  const b = base(phonemes[pos]);
  const name = LETTER_NAMES[b] ?? b;
  const { ordinal, count } = ordinalOf(phonemes, pos);
  const arabic = /[؀-ۿ]/.test(b) ? ` (${b})` : "";
  return `${count > 1 ? `${ordinal}. ` : ""}${name}${arabic}`;
}

/** Erste Stelle, an der [marks] eine der Ziffern in [digits] hat (bei mehreren die mit der höchsten Ziffer). */
function markedPos(marks: string | undefined, digits: string): number {
  if (!marks) return -1;
  let best = -1;
  for (let i = 0; i < marks.length; i++) {
    if (!digits.includes(marks[i])) continue;
    if (best < 0 || marks[i] > marks[best]) best = i;
  }
  return best;
}

function detailFor(errorClass: string, holds: WordHolds | undefined, pos: number, heard?: string, wrongVowel?: [string, string]): string {
  switch (errorClass) {
    case "tafkheem": {
      const t = holds?.tafkheem[pos];
      if (t === "1" || t === "2") return "zu hell gesprochen (Tafḫīm fehlt)";
      if (t === "0") return "zu dunkel gesprochen (sollte hell sein)";
      return "Tafḫīm/Tarqīq prüfen";
    }
    case "ghunna":
      return "Ghunna zu kurz oder fehlt (2 Ḥarakāt)";
    case "qalqalah":
      return holds?.qalqalah[pos] && holds.qalqalah[pos] !== "0" ? "ohne Qalqala" : "Qalqala prüfen";
    case "missing_shadda":
      return "ohne Šadda (nicht verdoppelt)";
    case "madd_natural": {
      const kind = MADD_KINDS[holds?.madd[pos] ?? ""];
      return kind ? `${kind.name} zu kurz (richtig: ${kind.range} Ḥarakāt)` : "Madd zu kurz";
    }
    case "long_vowel":
    case "vowel_length":
    case "short_vowel":
      if (wrongVowel) {
        const [exp, obs] = wrongVowel;
        return `${VOWEL_NAMES[obs] ?? obs} statt ${VOWEL_NAMES[exp] ?? exp}`;
      }
      return errorClass === "short_vowel" ? "falscher Vokal" : "Vokallänge prüfen";
    default:
      if (!heard) return "Aussprache prüfen";
      // gehört wurde ein Vokal statt eines Buchstabens (z. B. verkürzter Madd: ā → a)
      if (heard in VOWEL_NAMES) return `klang wie ${VOWEL_NAMES[heard]}`;
      return `klang wie ${LETTER_NAMES[base(heard)] ?? heard} (${base(heard)})`;
  }
}

/** Erste Stelle, an der sich [a] und [b] unterscheiden; -1 wenn gleich. */
function firstDiff(a: string, b: string): number {
  const ca = [...a], cb = [...b];
  for (let i = 0; i < Math.max(ca.length, cb.length); i++) if (ca[i] !== cb[i]) return i;
  return -1;
}

/**
 * Beschreibt die Fehlerstelle. [phonemes]: Lautschrift des Wortes; [word]: Uthmani-Wort; [holds]: Markierungen der
 * Referenz; [expected]/[observed]: erwartete und gehörte Lautfolge aus dem Tilawa-Ereignis.
 */
export function describeSite(
  errorClass: string,
  phonemes: string,
  word: string,
  holds: WordHolds | undefined,
  expected: string,
  observed: string,
): SiteInfo | null {
  let pos = -1;
  let heard: string | undefined;
  let wrongVowel: [string, string] | undefined;

  switch (errorClass) {
    case "missing_shadda": pos = markedPos(holds?.gem, "1"); break;
    case "ghunna": pos = markedPos(holds?.nasal, "1"); break;
    case "madd_natural": pos = markedPos(holds?.madd, "1234567"); break;
    case "qalqalah": pos = markedPos(holds?.qalqalah, "12"); break;
    case "tafkheem": {
      // gehörte Lautfolge mit hellem statt dunklem Laut (ʀ → ر, ɫ → ل) oder umgekehrt
      const d = firstDiff(expected, observed);
      pos = d >= 0 && d < phonemes.length && observed.length === expected.length ? d : markedPos(holds?.tafkheem, "12");
      break;
    }
    default: {
      // Vokal-/Konsonantenfehler: erwartete und gehörte Lautfolge unterscheiden sich an einer Stelle
      const d = firstDiff(expected, observed);
      if (d >= 0) {
        pos = d;
        const exp = [...expected][d] ?? "";
        const obs = [...observed][d] ?? "";
        if (errorClass.startsWith("consonant_")) heard = obs || undefined;
        else if (exp && obs) wrongVowel = [exp, obs];
        // bei kurzen Vokalen ist der Buchstabe gemeint, der den Vokal trägt
        if (isShortVowel(exp) || isShortVowel(obs)) pos = consonantBefore(phonemes, d);
      }
    }
  }
  if (pos < 0 || pos >= phonemes.length) {
    // Stelle unbekannt: wenigstens die Art des Fehlers nennen
    const detail = detailFor(errorClass, holds, -1, heard, wrongVowel);
    return { letter: "", letterText: "", detail, hlStart: -1, hlEnd: -1 };
  }

  const letter = phonemes[pos];
  const { ordinal } = ordinalOf(phonemes, pos);
  const [hlStart, hlEnd] = locateInScript(word, letter, ordinal);
  let detail = detailFor(errorClass, holds, pos, heard, wrongVowel);
  // Verdopplung/Ghunna am Wortanfang ohne Šadda im Schriftbild: Idġām über die Wortgrenze
  // (z. B. بَرْقٌۭ يَجْعَلُونَ – das Tanwīn des vorigen Wortes verschmilzt mit dem Yā)
  if ((errorClass === "missing_shadda" || errorClass === "ghunna") && pos === 0 && hlStart >= 0 &&
    !word.slice(hlStart, hlEnd).includes("\u0651")) {
    detail = errorClass === "ghunna"
      ? "Ghunna des Idġām zu kurz (Nūn/Tanwīn des vorigen Wortes verschmilzt mit diesem Buchstaben)"
      : "ohne Idġām (Nūn/Tanwīn des vorigen Wortes verschmilzt mit diesem Buchstaben)";
  }
  return { letter, letterText: letterLabel(phonemes, pos), detail, hlStart, hlEnd };
}
