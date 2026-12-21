import { initMonthDayPeriodPickers } from "../month-day-period-picker";

// the listeners are added to the document once, however often the pickers are initialized
describe("month-day-period-picker", () => {
  beforeEach(() => {
    document.documentElement.lang = "de";
  });

  afterEach(() => {
    document.body.replaceChildren();
    vi.useRealTimers();
  });

  function renderPicker({ startDay = "", startMonth = "", endDay = "", endMonth = "" } = {}) {
    document.body.innerHTML = `
      <input id="startDay" value="${startDay}" /><input id="startMonth" value="${startMonth}" />
      <input id="endDay" value="${endDay}" /><input id="endMonth" value="${endMonth}" />
      <div data-month-day-period-picker hidden
           data-start-day-input="startDay" data-start-month-input="startMonth"
           data-end-day-input="endDay" data-end-month-input="endMonth">
        <button popovertarget="picker">Im Kalender wählen</button>
        <div popover id="picker">
          <p data-month-day-period-picker-instruction data-start="Erster Tag?" data-end="Letzter Tag?"></p>
          <button type="button" data-month-day-period-picker-previous>zurück</button>
          <p data-month-day-period-picker-month></p>
          <button type="button" data-month-day-period-picker-next>vor</button>
          <ol data-month-day-period-picker-days data-start-mark="erster Tag" data-end-mark="letzter Tag"></ol>
        </div>
      </div>
    `;
    const popover = document.querySelector("[popover]");
    popover.hidePopover = vi.fn();
    initMonthDayPeriodPickers();
    return popover;
  }

  function open(popover) {
    const event = new Event("beforetoggle");
    event.newState = "open";
    popover.dispatchEvent(event);
  }

  const month = () => document.querySelector("[data-month-day-period-picker-month]").textContent;
  const instruction = () => document.querySelector("[data-month-day-period-picker-instruction]").textContent;
  const day = (number) => document.querySelector(`[data-month-day-period-picker-day="${CSS.escape(number)}"]`);
  const value = (id) => document.querySelector(`#${id}`).value;

  it("shows the picker, it is hidden without script", () => {
    renderPicker();
    expect(document.querySelector("[data-month-day-period-picker]").hidden).toBe(false);
  });

  it("opens at the month of the start with the days of the month and no weekdays", () => {
    const popover = renderPicker({ startDay: "27", startMonth: "12", endDay: "30", endMonth: "12" });
    open(popover);

    expect(month()).toBe("Dezember");
    expect(instruction()).toBe("Erster Tag?");
    expect(document.querySelectorAll("[data-month-day-period-picker-day]")).toHaveLength(31);
    expect(day(24).textContent).toBe("24. Dezember");
  });

  it("opens at the current month without a start", () => {
    vi.useFakeTimers({ toFake: ["Date"] });
    vi.setSystemTime(new Date(2026, 5, 15));
    const popover = renderPicker();
    open(popover);

    expect(month()).toBe("Juni");
    expect(document.querySelectorAll("[data-month-day-period-picker-day]")).toHaveLength(30);
  });

  it("marks the period of the inputs, crossing the new year", () => {
    const popover = renderPicker({ startDay: "24", startMonth: "12", endDay: "6", endMonth: "1" });
    open(popover);

    expect(day(24).dataset.start !== undefined).toBe(true);
    expect(day(24).textContent).toBe("24. Dezember, erster Tag");
    expect(day(31).dataset.inRange !== undefined).toBe(true);
    expect(day(23).dataset.inRange !== undefined).toBe(false);

    document.querySelector("[data-month-day-period-picker-next]").click();
    expect(month()).toBe("Januar");
    expect(day(6).dataset.end !== undefined).toBe(true);
    expect(day(1).dataset.inRange !== undefined).toBe(true);
    expect(day(7).dataset.inRange !== undefined).toBe(false);
  });

  it("offers february with its 29th, but not to choose it", () => {
    const popover = renderPicker({ startDay: "1", startMonth: "3" });
    open(popover);
    document.querySelector("[data-month-day-period-picker-previous]").click();

    expect(month()).toBe("Februar");
    expect(day(29).disabled).toBe(true);
    expect(day(28).disabled).toBe(false);
  });

  it("takes the first day chosen as start and end, then the second one as end and closes", () => {
    const popover = renderPicker({ startDay: "1", startMonth: "12", endDay: "2", endMonth: "12" });
    const inputs = [];
    const changes = [];
    const controller = new AbortController();
    const { signal } = controller;
    document.addEventListener(
      "input",
      (event) => {
        inputs.push(event.target.id);
      },
      { signal },
    );
    document.addEventListener(
      "change",
      (event) => {
        changes.push(event.target.id);
      },
      { signal },
    );
    onTestFinished(() => controller.abort());
    open(popover);

    day(27).click();
    expect([value("startDay"), value("startMonth"), value("endDay"), value("endMonth")]).toEqual([
      "27",
      "12",
      "27",
      "12",
    ]);
    expect(inputs).toEqual(["startDay", "endDay"]);
    expect(changes).toEqual(["endDay"]);
    expect(instruction()).toBe("Letzter Tag?");
    expect(popover.hidePopover).not.toHaveBeenCalled();

    day(30).click();
    expect([value("startDay"), value("startMonth"), value("endDay"), value("endMonth")]).toEqual([
      "27",
      "12",
      "30",
      "12",
    ]);
    expect(changes).toEqual(["endDay", "endDay"]);
    expect(popover.hidePopover).toHaveBeenCalled();
  });

  it("takes the same day chosen twice as a single day", () => {
    const popover = renderPicker({ startDay: "24", startMonth: "12", endDay: "26", endMonth: "12" });
    open(popover);

    day(24).click();
    day(24).click();

    expect([value("startDay"), value("startMonth"), value("endDay"), value("endMonth")]).toEqual([
      "24",
      "12",
      "24",
      "12",
    ]);
    expect(popover.hidePopover).toHaveBeenCalled();
  });

  it("takes a day before the start as first day, a period over the new year ends in a month paged forward to", () => {
    const popover = renderPicker({ startDay: "1", startMonth: "12", endDay: "1", endMonth: "12" });
    const period = () => [value("startDay"), value("startMonth"), value("endDay"), value("endMonth")];
    const previous = () => document.querySelector("[data-month-day-period-picker-previous]").click();
    const next = () => document.querySelector("[data-month-day-period-picker-next]").click();

    // earlier in the month of the start
    open(popover);
    day(24).click();
    day(20).dispatchEvent(new Event("pointerover", { bubbles: true }));
    expect(day(22).dataset.inRange !== undefined).toBe(true);
    expect(day(1).dataset.inRange !== undefined).toBe(false);
    day(20).click();
    expect(period()).toEqual(["20", "12", "24", "12"]);
    expect(popover.hidePopover).toHaveBeenCalledTimes(1);

    // in a month paged back to
    open(popover);
    day(24).click();
    previous();
    day(1).click();
    expect(period()).toEqual(["1", "11", "24", "12"]);
    expect(popover.hidePopover).toHaveBeenCalledTimes(2);

    // in a month paged forward to, over the new year. it opens at the month of the start, november
    open(popover);
    next();
    day(27).click();
    next();
    day(2).click();
    expect(period()).toEqual(["27", "12", "2", "1"]);
  });

  it("shows the period the day pointed at would end, without changing the inputs", () => {
    const popover = renderPicker({ startDay: "10", startMonth: "8", endDay: "10", endMonth: "8" });
    open(popover);
    day(10).click();

    day(14).dispatchEvent(new Event("pointerover", { bubbles: true }));
    expect(day(12).dataset.inRange !== undefined).toBe(true);
    expect(day(14).dataset.end !== undefined).toBe(true);
    expect(value("endDay")).toBe("10");

    day(14).dispatchEvent(new Event("pointerout", { bubbles: true }));
    expect(day(12).dataset.inRange !== undefined).toBe(false);
  });
});
