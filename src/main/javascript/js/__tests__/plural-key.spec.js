import pluralKey, { pluralCategory } from "../plural-key";

describe("plural-key", function () {
  afterEach(function () {
    document.documentElement.removeAttribute("lang");
  });

  const hasEveryKey = () => true;
  const oneAndOther = (key) => key.endsWith(".one") || key.endsWith(".other");

  it("uses the four slovenian forms", function () {
    document.documentElement.lang = "sl";
    expect(pluralKey("persons", 1, hasEveryKey)).toBe("persons.one");
    expect(pluralKey("persons", 2, hasEveryKey)).toBe("persons.two");
    expect(pluralKey("persons", 3, hasEveryKey)).toBe("persons.few");
    expect(pluralKey("persons", 4, hasEveryKey)).toBe("persons.few");
    expect(pluralKey("persons", 5, hasEveryKey)).toBe("persons.other");
    expect(pluralKey("persons", 101, hasEveryKey)).toBe("persons.one");
    expect(pluralKey("persons", 102, hasEveryKey)).toBe("persons.two");
  });

  it("uses one and other for german and english", function () {
    for (const lang of ["de", "en", "el"]) {
      document.documentElement.lang = lang;
      expect(pluralKey("persons", 1, oneAndOther)).toBe("persons.one");
      expect(pluralKey("persons", 2, oneAndOther)).toBe("persons.other");
      expect(pluralKey("persons", 0, oneAndOther)).toBe("persons.other");
    }
  });

  it("returns the plural category of the page language", function () {
    document.documentElement.lang = "sl";
    expect([1, 2, 3, 5, 1.5].map((count) => pluralCategory(count))).toEqual(["one", "two", "few", "other", "few"]);
    document.documentElement.lang = "en";
    expect([1, 2, 5].map((count) => pluralCategory(count))).toEqual(["one", "other", "other"]);
  });

  it("uses german plural rules for unsupported browser languages", function () {
    document.documentElement.lang = "ru";
    expect(pluralKey("persons", 21, oneAndOther)).toBe("persons.other");
    expect(pluralKey("persons", 1, oneAndOther)).toBe("persons.one");

    document.documentElement.lang = "sl-SI";
    expect(pluralKey("persons", 102, hasEveryKey)).toBe("persons.two");
  });

  it("falls back to other when the category has no message", function () {
    document.documentElement.lang = "sl";
    expect(pluralKey("persons", 2, oneAndOther)).toBe("persons.other");
    expect(pluralKey("persons", 3, oneAndOther)).toBe("persons.other");
  });
});
