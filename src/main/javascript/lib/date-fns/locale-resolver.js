import { enUS as en } from "date-fns/locale/en-US";

// the locale is shared on purpose between all bundles via the global object.
/* eslint-disable unicorn/no-global-object-property-assignment, unicorn/no-top-level-side-effects */

globalThis.__datefnsLocale__ ||= en;

export function setLocale(locale) {
  globalThis.__datefnsLocale__ = locale;
}

/* eslint-enable unicorn/no-global-object-property-assignment, unicorn/no-top-level-side-effects */

export default function resolveLocale() {
  return globalThis.__datefnsLocale__;
}
