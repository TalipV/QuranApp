// Baut die Tilawa-WebView-Seite nach app/src/main/assets/recitation/
// und lädt das Tilawa-Modell herunter (gecacht in .cache/, geprüft per sha256).
import { build } from "esbuild";
import { copyFile, mkdir, readFile, rm, writeFile } from "node:fs/promises";
import { createHash } from "node:crypto";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const out = join(here, "..", "app", "src", "main", "assets", "recitation");
const cache = join(here, ".cache");
await mkdir(out, { recursive: true });
await mkdir(cache, { recursive: true });

// QuranApp-Patch für @tilawa/core: Aussprache-Fehler bekommen „sitePos“ (Lautposition im Wort), damit die App
// den betroffenen Buchstaben benennen kann (z. B. „2. Rā zu hell“). Idempotent; passt eine künftige Tilawa-Version
// nicht mehr, gibt es nur eine Warnung (die App nennt dann den Buchstaben nicht, alles andere läuft weiter).
{
  const checker = join(here, "node_modules", "@tilawa", "core", "dist", "engine", "checker.js");
  let src = await readFile(checker, "utf8");
  if (!src.includes("sitePos")) {
    // Tilawa 2.5: alle Aussprache-Urteile (Engine und v5-Wortprüfer) laufen über emitPronJudgment; die Lautposition
    // steckt im Schlüssel der Stelle (d<pos>@…, gem<pos>, tafkheem<pos>, ghunna<pos>, qalqalah<pos>). Bei Vokal- und
    // Konsonantenfehlern ganzer Wörter (w<wi>) ermittelt site.ts die Stelle aus erwartet/gehört.
    const edits = [
      ["            ...(j.madd ? { madd: j.madd } : {}),\n        };",
        "            ...(j.madd ? { madd: j.madd } : {}),\n            ...((m) => (m ? { sitePos: Number(m[1]) - words[wi].start } : {}))(/^(?:d|gem|tafkheem|ghunna|qalqalah)(\\d+)/.exec(key)),\n        };"],
    ];
    if (edits.every(([from]) => src.split(from).length === 2)) {
      for (const [from, to] of edits) src = src.replace(from, to);
      await writeFile(checker, src);
      console.log("Tilawa-Patch (sitePos) angewendet");
    } else {
      console.warn("WARNUNG: Tilawa-Patch (sitePos) passt nicht zu dieser Version – Buchstaben werden nicht benannt");
    }
  }
}

// QuranApp-Patch für @tilawa/core: Madd-Prüfung ab dem ersten Madd. Die Engine misst Madds relativ zum natürlichen
// Madd des Rezitators, bildet diesen Maßstab aber erst nach 5 gehörten natürlichen Madds – bis dahin wurde jeder Madd
// (auch Muttaṣil) übersprungen, und jeder Mikrofonstart beginnt neu. Vorläufiger Maßstab: 2 × mittlerer kurzer Vokal
// (ein natürlicher Madd = 2 Ḥarakāt). Geprüft mit Alafasy/Husary/Minshawy: Muttaṣil auf 2 Ḥarakāt gekürzt → gemeldet,
// Originale → keine Meldung.
{
  const duration = join(here, "node_modules", "@tilawa", "core", "dist", "engine", "duration.js");
  let src = await readFile(duration, "utf8");
  const from = "const median = unit.count >= this.minVowels ? unit.median() : null;";
  // Abschaltbar über die App-Einstellung (globalThis.__quranappMaddEarly = false, setzt main.ts je Sitzung)
  const to = "const median = unit.count >= this.minVowels ? unit.median() : (s.kind === \"madd\" && globalThis.__quranappMaddEarly !== false && this.rate.count >= this.minVowels ? 2 * this.rate.median() : null);";
  if (!src.includes("__quranappMaddEarly")) {
    if (src.split(from).length === 2) {
      await writeFile(duration, src.replace(from, to));
      console.log("Tilawa-Patch (Madd-Maßstab) angewendet");
    } else {
      console.warn("WARNUNG: Tilawa-Patch (Madd-Maßstab) passt nicht zu dieser Version – Madds erst nach 5 natürlichen Madds");
    }
  }
}

await build({
  entryPoints: [join(here, "src", "main.ts")],
  bundle: true,
  format: "esm",
  target: "es2022",
  minify: true,
  outfile: join(out, "bundle.js"),
  logLevel: "info",
});

await copyFile(join(here, "src", "index.html"), join(out, "index.html"));
await copyFile(
  join(here, "node_modules", "onnxruntime-web", "dist", "ort-wasm-simd-threaded.wasm"),
  join(out, "ort-wasm-simd-threaded.wasm"),
);

// Alle Modellstufen aus src/model.json („tiers“) von tilawa.dev, geprüft gegen die sha256 der Tilawa-Registry.
// Abgelegt als model-<stufe>.onnx; die App wählt die Stufe in ihren Einstellungen.
const { MODEL_REGISTRY, DEFAULTS, REFERENCES } = await import("@tilawa/core");
const { tiers: tierNames } = JSON.parse(await readFile(join(here, "src", "model.json"), "utf8"));
const inventories = new Set();
for (const tierName of tierNames) {
  const tier = MODEL_REGISTRY.tiers.find((t) => t.tier === tierName);
  if (!tier) throw new Error(`Unbekannte Modellstufe: ${tierName}`);
  const modelUrl = `${DEFAULTS.assetBase}${tier.base}${tier.manifest.file ?? "model.onnx"}`;
  const cached = join(cache, `${tier.id}-${tier.version}.onnx`);
  const valid = async () => {
    const bytes = await readFile(cached).catch(() => null);
    return bytes !== null && createHash("sha256").update(bytes).digest("hex") === tier.sha256;
  };
  if (!(await valid())) {
    console.log(`Lade Modell ${tier.id}@${tier.version} (${(tier.bytes / 1e6).toFixed(0)} MB) …`);
    const res = await fetch(modelUrl);
    if (!res.ok) throw new Error(`${modelUrl}: HTTP ${res.status}`);
    await writeFile(cached, Buffer.from(await res.arrayBuffer()));
    if (!(await valid())) throw new Error(`${modelUrl}: sha256 stimmt nicht`);
  }
  await copyFile(cached, join(out, `model-${tierName}.onnx`));
  inventories.add(tier.manifest.inventory);
  console.log(`Modell ${tierName}: ${tier.id}@${tier.version}`);
}

// Tilawa-v5-Wortprüfer (2,2 MB, ab 2.5.0): prüft im Aussprache-Modus jedes fertige Wort mit dem Umgebungs-Audio.
// Für beide Stufen gleich, abgelegt als word-verifier.onnx.
{
  const v = MODEL_REGISTRY.verifier;
  if (!v) throw new Error("Tilawa-Registry enthält keinen Wortprüfer mehr");
  const url = `${DEFAULTS.assetBase}${v.base}${v.file}`;
  const cached = join(cache, `${v.id}-${v.version}.onnx`);
  const valid = async () => {
    const bytes = await readFile(cached).catch(() => null);
    return bytes !== null && createHash("sha256").update(bytes).digest("hex") === v.sha256;
  };
  if (!(await valid())) {
    console.log(`Lade Wortprüfer ${v.id}@${v.version} (${(v.bytes / 1e6).toFixed(1)} MB) …`);
    const res = await fetch(url);
    if (!res.ok) throw new Error(`${url}: HTTP ${res.status}`);
    await writeFile(cached, Buffer.from(await res.arrayBuffer()));
    if (!(await valid())) throw new Error(`${url}: sha256 stimmt nicht`);
  }
  await copyFile(cached, join(out, "word-verifier.onnx"));
  console.log(`Wortprüfer: ${v.id}@${v.version}`);
}

// Quran-Referenz passend zu den Modellen (Inventar aus dem Modell-Manifest) liegt im npm-Paket;
// sie wird als reference.json abgelegt, damit main.ts/smoke.ts nichts über Versionen wissen müssen.
if (inventories.size !== 1) throw new Error(`Modellstufen brauchen verschiedene Referenzen: ${[...inventories]}`);
const reference = REFERENCES[[...inventories][0]];
if (!reference) throw new Error(`Keine Referenz für Inventar ${[...inventories][0]}`);
const refBytes = await readFile(join(here, "node_modules", "@tilawa", "core", "assets", reference.path.split("/").pop()));
if (createHash("sha256").update(refBytes).digest("hex") !== reference.sha256) {
  throw new Error(`${reference.version}: sha256 stimmt nicht`);
}
await writeFile(join(out, "reference.json"), refBytes);

// Wortanzahl je Aya (eine Zeile je Sure, durch Komma getrennt) für die App: Die Wort-Umrisse der Mushaf-Seite
// werden damit gezählt (AyahWordCounts.kt), damit auch das letzte Wort einer Aya markierbar ist.
{
  const ref = JSON.parse(refBytes.toString("utf8"));
  const lines = [];
  for (const a of ref.ayahs) (lines[a.s - 1] ??= [])[a.a - 1] = a.w.length;
  await writeFile(join(out, "word-counts.txt"), lines.map((l) => l.join(",")).join("\n") + "\n");
}
console.log(`Referenz ${reference.version}`);

// Reste älterer Versionen entfernen
for (const old of ["corpus.json", "quran.json", "ref-v2.json", "model.onnx"]) await rm(join(out, old), { force: true });

console.log(`Fertig: ${out}`);
