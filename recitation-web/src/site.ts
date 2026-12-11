/**
 * QuranApp: Welcher Buchstabe ist bei einem Aussprache-Fehler gemeint?
 *
 * Tilawa beschreibt Wörter in einer Lautschrift (`tilawa-atomic-v3`): Konsonanten als arabische Buchstaben,
 * kurze Vokale als a/i/u, lange als A/I/U, „|“ als Wortgrenze. Aus der Lautposition des Fehlers (`sitePos`,
 * per Build-Patch geliefert, siehe build.mjs) oder dem Unterschied zwischen erwarteter und gehörter Lautfolge
 * bestimmen wir den Laut, zählen, der wievielte dieser Art im Wort er ist, und suchen ihn im Uthmani-Schriftbild,
 * damit die App ihn einfärben kann.
 */

const LETTER_NAMES: Record<string, string> = {
  "ء": "Hamza", "ب": "Bā", "ت": "Tā", "ث": "Ṯā", "ج": "Ǧīm", "ح": "Ḥā", "خ": "Ḫā", "د": "Dāl", "ذ": "Ḏāl",
  "ر": "Rā", "ز": "Zāy", "س": "Sīn", "ش": "Šīn", "ص": "Ṣād", "ض": "Ḍād", "ط": "Ṭā", "ظ": "Ẓā", "ع": "ʿAin",
  "غ": "Ġain", "ف": "Fā", "ق": "Qāf", "ك": "Kāf", "ل": "Lām", "م": "Mīm", "ن": "Nūn", "ه": "Hā", "و": "Wāw",
  "ي": "Yā", "ں": "Nūn", "A": "langes ā", "I": "langes ī", "U": "langes ū",
};

const VOWEL_NAMES: Record<string, string> = { a: "Fatḥa", i: "Kasra", u: "Ḍamma" };

/** Buchstaben im Uthmani-Text, die für einen Laut stehen können. */
const SCRIPT_FORMS: Record<string, string> = {
  "ء": "ءأإؤئٔ", "ت": "تة", "ه": "هة", "ي": "يى", "ں": "ن", "A": "اىٰ", "I": "يى", "U": "و",
};

const isVowel = (p: string) => p === "a" || p === "i" || p === "u";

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

/** Wievielter Laut dieser Art bis [pos] (aufeinanderfolgende gleiche Laute = Verdopplung zählen einmal) und wie viele insgesamt. */
function ordinalOf(phonemes: string, pos: number): { ordinal: number; count: number } {
  const target = phonemes[pos];
  let ordinal = 0;
  let count = 0;
  for (let i = 0; i < phonemes.length; i++) {
    if (phonemes[i] !== target || (i > 0 && phonemes[i - 1] === target)) continue;
    count++;
    if (i <= pos) ordinal = count;
  }
  return { ordinal, count };
}

/** Bereich des [ordinal]-ten Buchstabens für [phoneme] im Uthmani-Wort (mit folgenden Vokal-/Lesezeichen). */
function locateInScript(word: string, phoneme: string, ordinal: number): [number, number] {
  const forms = SCRIPT_FORMS[phoneme] ?? phoneme;
  let seen = 0;
  for (let i = 0; i < word.length; i++) {
    if (!forms.includes(word[i])) continue;
    seen++;
    if (seen !== ordinal) continue;
    let end = i + 1;
    while (end < word.length && /\p{Mn}/u.test(word[end])) end++;
    return [i, end];
  }
  return [-1, -1];
}

/** Die Lautposition des nächsten Konsonanten vor [pos] (für Vokalfehler: „Kasra auf dem Rā“). */
function consonantBefore(phonemes: string, pos: number): number {
  for (let i = pos - 1; i >= 0; i--) if (!isVowel(phonemes[i]) && phonemes[i] !== "|") return i;
  return -1;
}

function letterLabel(phonemes: string, pos: number): string {
  const p = phonemes[pos];
  const name = LETTER_NAMES[p] ?? p;
  const { ordinal, count } = ordinalOf(phonemes, pos);
  const arabic = /[؀-ۿ]/.test(p) ? ` (${p === "ں" ? "ن" : p})` : "";
  return `${count > 1 ? `${ordinal}. ` : ""}${name}${arabic}`;
}

function detailFor(errorClass: string, expected: string, observed: string, heardLetter?: string, wrongVowel?: [string, string]): string {
  const dark = (c: string) => c === "mofakham" || c === "low_mofakham";
  switch (errorClass) {
    case "tafkheem":
      if (dark(expected) && observed === "moraqaq") return "zu hell gesprochen (Tafkhīm fehlt)";
      if (expected === "moraqaq" && dark(observed)) return "zu dunkel gesprochen (sollte hell sein)";
      return "Tafkhīm/Tarqīq prüfen";
    case "ghunna":
      if (observed === "none") return "ohne Ghunna";
      if (expected === "held" && observed === "nasal") return "Ghunna zu kurz";
      if (expected === "none") return "Ghunna, wo keine hingehört";
      return "Ghunna prüfen";
    case "qalqalah":
      if (observed === "none") return "ohne Qalqala";
      if (expected === "none") return "Qalqala, wo keine hingehört";
      return "Qalqala prüfen";
    case "missing_shadda":
      return "ohne Shadda (nicht verdoppelt)";
    case "madd_natural":
      return "Madd zu kurz";
    case "short_vowel":
      return wrongVowel ? `${VOWEL_NAMES[wrongVowel[1]] ?? wrongVowel[1]} statt ${VOWEL_NAMES[wrongVowel[0]] ?? wrongVowel[0]}` : "falscher Vokal";
    default:
      return heardLetter ? `klang wie ${LETTER_NAMES[heardLetter] ?? heardLetter} (${heardLetter})` : "Aussprache prüfen";
  }
}

/**
 * Beschreibt die Fehlerstelle. [phonemes]: Lautschrift des Wortes; [word]: Uthmani-Wort;
 * [sitePos]: Lautposition (aus dem Patch) oder undefined; [expected]/[observed]: aus dem Tilawa-Ereignis.
 */
export function describeSite(
  errorClass: string,
  phonemes: string,
  word: string,
  sitePos: number | undefined,
  expected: string,
  observed: string,
): SiteInfo | null {
  let pos = sitePos ?? -1;
  let heardLetter: string | undefined;
  let wrongVowel: [string, string] | undefined;

  // Vokal-/Konsonantenfehler: erwartete und gehörte Lautfolge unterscheiden sich an genau einer Stelle
  if (errorClass === "short_vowel" || errorClass.startsWith("consonant_")) {
    if (expected.length === observed.length) {
      const diff = [...expected].findIndex((p, i) => p !== observed[i]);
      if (diff >= 0) {
        pos = diff;
        if (errorClass === "short_vowel") wrongVowel = [expected[diff], observed[diff]];
        else heardLetter = observed[diff];
      }
    }
    // bei Vokalfehlern ist der Buchstabe gemeint, der den Vokal trägt
    if (errorClass === "short_vowel" && pos >= 0) pos = consonantBefore(phonemes, pos);
  }
  if (pos < 0 || pos >= phonemes.length || phonemes[pos] === "|") return null;

  const letter = phonemes[pos];
  const { ordinal } = ordinalOf(phonemes, pos);
  const [hlStart, hlEnd] = locateInScript(word, letter, ordinal);
  return {
    letter,
    letterText: letterLabel(phonemes, pos),
    detail: detailFor(errorClass, expected, observed, heardLetter, wrongVowel),
    hlStart,
    hlEnd,
  };
}
