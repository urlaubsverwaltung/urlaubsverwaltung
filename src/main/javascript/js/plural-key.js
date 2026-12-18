/**
 * Picks the message key for a count by the plural rules of the page language, e.g. "persons.one", "persons.two",
 * "persons.few" or "persons.other". Slovenian has four forms (1 oseba, 2 osebi, 3 osebe, 5 oseb) where German and
 * English have two, so a language only defines the keys it needs and every missing one falls back to "other".
 *
 * @param {string} key message key without the plural suffix
 * @param {number} count
 * @param {(key: string) => boolean} exists whether a message for the given key is available
 * @returns {string}
 */
export default function pluralKey(key, count, exists) {
  const candidate = `${key}.${pluralCategory(count)}`;
  return exists(candidate) ? candidate : `${key}.other`;
}

/**
 * The plural category of the count in the page language: "zero", "one", "two", "few", "many" or "other".
 *
 * @param {number} count
 * @returns {string}
 */
export function pluralCategory(count) {
  // the language of the page (th:lang), a german page on an english browser uses german plural rules
  const language = (document.documentElement.lang || "de").split("-")[0];
  const locale = ["de", "en", "el", "sl"].includes(language) ? language : "de";
  return new Intl.PluralRules(locale).select(count);
}
