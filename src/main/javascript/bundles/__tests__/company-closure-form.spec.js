vi.mock("../../js/common", () => ({}));
vi.mock("../../components/back-button", () => ({}));
vi.mock("../../components/datepicker", () => ({
  createDatepicker: vi.fn(),
  morphKeepingDatepickers: vi.fn(),
}));

describe("company-closure-form", () => {
  beforeEach(() => {
    vi.resetModules();
  });

  afterEach(() => {
    document.body.replaceChildren();
  });

  it("loads the impact with the date of the duetChange event, as the hidden input still holds the old one", async () => {
    document.body.innerHTML = `
      <form>
        <input type="hidden" name="_csrf" value="secret" />
        <duet-date-picker name="validFrom"><input type="hidden" name="validFrom" value="2026-11-06" /></duet-date-picker>
        <turbo-frame data-company-closure-impact data-src="/web/company-closure/new/impact"></turbo-frame>
      </form>
    `;
    await import("../company-closure-form.js");

    document
      .querySelector("duet-date-picker")
      .dispatchEvent(new CustomEvent("duetChange", { bubbles: true, detail: { value: "2027-01-06" } }));

    const source = new URL(document.querySelector("turbo-frame").getAttribute("src"), "http://localhost");
    expect(source.pathname).toBe("/web/company-closure/new/impact");
    expect(source.searchParams.get("validFrom")).toBe("2027-01-06");
    expect(source.searchParams.has("_csrf")).toBe(false);
  });

  it("keeps the impact when a name changes, the names do not change it", async () => {
    document.body.innerHTML = `
      <form>
        <input name="names[0].name" value="Sommerpause" />
        <turbo-frame data-company-closure-impact data-src="/web/company-closure/new/impact"></turbo-frame>
      </form>
    `;
    await import("../company-closure-form.js");
    const frame = document.querySelector("turbo-frame");
    const loaded = frame.getAttribute("src");

    const name = document.querySelector("input");
    name.value = "Winterpause";
    name.dispatchEvent(new Event("change", { bubbles: true }));

    expect(frame.getAttribute("src")).toBe(loaded);
  });

  it("loads the entries with enough vacation days once they are shown", async () => {
    document.body.innerHTML = `
      <details>
        <summary>2 Einträge mit genug Urlaubstagen</summary>
        <turbo-frame data-company-closure-impact-sufficient data-src="/web/company-closure/new/impact?sufficient=true"></turbo-frame>
      </details>
    `;
    await import("../company-closure-form.js");
    const details = document.querySelector("details");
    const frame = document.querySelector("turbo-frame");

    details.dispatchEvent(new Event("toggle"));
    expect(frame.hasAttribute("src")).toBe(false);

    details.open = true;
    details.dispatchEvent(new Event("toggle"));
    expect(frame.getAttribute("src")).toBe("/web/company-closure/new/impact?sufficient=true");
  });

  it("loads no impact on a page without the form, e.g. the list turbo renders after a save", async () => {
    document.body.innerHTML = `<form><input name="validFrom" /></form>`;
    // an error in a listener does not reach dispatchEvent, it is reported to the window
    const errors = [];
    const onError = (event) => {
      errors.push(event.error);
    };
    globalThis.addEventListener("error", onError);

    try {
      await import("../company-closure-form.js");
      document.dispatchEvent(new Event("turbo:render"));
      document.querySelector("input").dispatchEvent(new Event("change", { bubbles: true }));
    } finally {
      globalThis.removeEventListener("error", onError);
    }

    expect(errors).toEqual([]);
  });
});
