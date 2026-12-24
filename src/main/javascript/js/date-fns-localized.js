import { setLocale } from "../lib/date-fns/locale-resolver";

const language = globalThis.uv.language.slice(0, 2);
const subtag = globalThis.uv.language.slice(3);

async function loadLocale() {
  switch (language) {
    case "de": {
      if (subtag.startsWith("AT")) {
        const { deAT } = await import("date-fns/locale/de-AT");
        setLocale(deAT);
      } else {
        const { de } = await import("date-fns/locale/de");
        setLocale(de);
      }
      break;
    }
    case "en": {
      if (subtag.startsWith("GB")) {
        const { enGB } = await import("date-fns/locale/en-GB");
        setLocale(enGB);
      }
      break;
    }
    case "el": {
      const { el } = await import("date-fns/locale/el");
      setLocale(el);
      break;
    }
    case "fr": {
      const { fr } = await import("date-fns/locale/fr");
      setLocale(fr);
      break;
    }
  }
}

// the locale is loaded lazily, await this before formatting dates on page load or they are formatted in en-US
export const localeLoaded = loadLocale();
