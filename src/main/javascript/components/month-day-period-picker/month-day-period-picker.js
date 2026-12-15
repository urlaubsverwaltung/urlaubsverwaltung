// a popover to pick a yearly recurring period with the pointer: its first and its last day, one month at a time. it
// fills the day and month inputs of the start and the end, typing into them stays the way for the keyboard. the days
// are shown without weekdays, they change from year to year.
//
// the markup is rendered by the server, hidden until this script shows it:
//
// <div data-month-day-period-picker hidden
//      data-start-day-input="id" data-start-month-input="id" data-end-day-input="id" data-end-month-input="id">
//   <button popovertarget="picker">…</button>
//   <div popover id="picker">
//     <p data-month-day-period-picker-instruction data-start="…" data-end="…"></p>
//     <button data-month-day-period-picker-previous>…</button>
//     <p data-month-day-period-picker-month></p>
//     <button data-month-day-period-picker-next>…</button>
//     <ol data-month-day-period-picker-days data-start-mark="…" data-end-mark="…"></ol>
//   </div>
// </div>
//
// the state of a picker is kept in its popover, the listeners are on the document: both survive a morph of the page.

import { slideFrom } from "../../js/motion";

const PICKER = "[data-month-day-period-picker]";
const DAY = "[data-month-day-period-picker-day]";

// a leap year, so february has its 29th
const LEAP_YEAR = 2000;

function daysInMonth(month) {
  return new Date(LEAP_YEAR, month, 0).getDate();
}

// a period must neither start nor end on the 29th of february, it does not exist every year
function isLeapDay({ month, day }) {
  return month === 2 && day === 29;
}

function sortKey({ month, day }) {
  return month * 100 + day;
}

function contains(start, end, monthDay) {
  if (!start || !end) {
    return false;
  }
  const [first, last, key] = [sortKey(start), sortKey(end), sortKey(monthDay)];
  // a period whose end lies before its start crosses the new year
  return last < first ? key >= first || key <= last : key >= first && key <= last;
}

function isSame(monthDay, other) {
  return Boolean(monthDay && other) && sortKey(monthDay) === sortKey(other);
}

function inputsOf(picker) {
  const input = (name) => document.querySelector(`#${CSS.escape(picker.dataset[name])}`);
  return {
    start: { day: input("startDayInput"), month: input("startMonthInput") },
    end: { day: input("endDayInput"), month: input("endMonthInput") },
  };
}

// the day and month of the inputs, or undefined while they are no day of the year
function readMonthDay({ day: dayInput, month: monthInput }) {
  const day = Number(dayInput.value.trim());
  const month = Number(monthInput.value.trim());
  const valid = Number.isInteger(month) && month >= 1 && month <= 12 && Number.isInteger(day);
  return valid && day >= 1 && day <= daysInMonth(month) ? { month, day } : undefined;
}

function readPeriod(picker) {
  const { start, end } = inputsOf(picker);
  return { start: readMonthDay(start), end: readMonthDay(end) };
}

// writes the day into its inputs like typing would and returns the inputs that changed
function writeMonthDay(inputs, { month, day }) {
  const changed = [];
  for (const [input, value] of [
    [inputs.day, String(day)],
    [inputs.month, String(month)],
  ]) {
    if (input.value !== value) {
      input.value = value;
      input.dispatchEvent(new Event("input", { bubbles: true }));
      changed.push(input);
    }
  }
  return changed;
}

function locale() {
  return document.documentElement.lang || undefined;
}

function dateOf({ month, day }) {
  return new Date(LEAP_YEAR, month - 1, day);
}

// the day of the month is shown, the rest of the date is read out only: "24. Dezember" or "December 24"
function dayContent(monthDay) {
  const parts = new Intl.DateTimeFormat(locale(), { day: "numeric", month: "long" }).formatToParts(dateOf(monthDay));
  return parts.map(({ type, value }) => {
    const span = document.createElement("span");
    span.textContent = value;
    if (type !== "day") {
      span.className = "sr-only";
    }
    return span;
  });
}

function renderDay(month, day) {
  const monthDay = { month, day };
  const button = document.createElement("button");
  button.type = "button";
  button.className = "month-day-period-picker__day";
  button.dataset.monthDayPeriodPickerDay = String(day);
  button.disabled = isLeapDay(monthDay);
  const mark = document.createElement("span");
  mark.className = "sr-only";
  mark.dataset.monthDayPeriodPickerMark = "";
  button.append(...dayContent(monthDay), mark);
  const item = document.createElement("li");
  item.append(button);
  return item;
}

// shows the given range on the days of the month. the marks read out tell the period of the inputs, a range shown
// while the last day is pointed at is not chosen yet
function markDays(popover, shown, period) {
  const days = popover.querySelector("[data-month-day-period-picker-days]");
  const month = Number(popover.dataset.month);
  for (const button of days.querySelectorAll(DAY)) {
    const monthDay = { month, day: Number(button.dataset.monthDayPeriodPickerDay) };
    button.toggleAttribute("data-start", isSame(monthDay, shown.start));
    button.toggleAttribute("data-end", isSame(monthDay, shown.end));
    button.toggleAttribute("data-in-range", contains(shown.start, shown.end, monthDay));
    const marks = [];
    if (isSame(monthDay, period.start)) {
      marks.push(days.dataset.startMark);
    }
    if (isSame(monthDay, period.end)) {
      marks.push(days.dataset.endMark);
    }
    button.querySelector("[data-month-day-period-picker-mark]").textContent = marks.map((m) => `, ${m}`).join("");
  }
}

function render(picker) {
  const popover = picker.querySelector("[popover]");
  const month = Number(popover.dataset.month);
  const instruction = popover.querySelector("[data-month-day-period-picker-instruction]");
  instruction.textContent = popover.dataset.step === "end" ? instruction.dataset.end : instruction.dataset.start;
  popover.querySelector("[data-month-day-period-picker-month]").textContent = new Intl.DateTimeFormat(locale(), {
    month: "long",
  }).format(dateOf({ month, day: 1 }));
  const days = popover.querySelector("[data-month-day-period-picker-days]");
  days.replaceChildren(...Array.from({ length: daysInMonth(month) }, (_, index) => renderDay(month, index + 1)));
  const period = readPeriod(picker);
  markDays(popover, period, period);
}

function open(picker) {
  const popover = picker.querySelector("[popover]");
  const { start } = readPeriod(picker);
  popover.dataset.step = "start";
  popover.dataset.month = String(start?.month ?? new Date().getMonth() + 1);
  render(picker);
}

function showMonth(picker, offset) {
  const popover = picker.querySelector("[popover]");
  const month = Number(popover.dataset.month);
  popover.dataset.month = String(((month - 1 + offset + 12) % 12) + 1);
  render(picker);
}

// the first day chosen is also the last one, until the last day is chosen: a single day needs no second choice and
// the inputs always hold a period
function choose(picker, button) {
  const popover = picker.querySelector("[popover]");
  const monthDay = { month: Number(popover.dataset.month), day: Number(button.dataset.monthDayPeriodPickerDay) };
  const inputs = inputsOf(picker);
  const changed =
    popover.dataset.step === "end"
      ? writeMonthDay(inputs.end, monthDay)
      : [...writeMonthDay(inputs.start, monthDay), ...writeMonthDay(inputs.end, monthDay)];
  // one change for the whole choice, listeners to it need not run for each input
  changed.at(-1)?.dispatchEvent(new Event("change", { bubbles: true }));

  if (popover.dataset.step === "end") {
    popover.hidePopover();
  } else {
    popover.dataset.step = "end";
    render(picker);
    // the list of days was rendered again, the focus stays on the chosen day
    popover.querySelector(`[data-month-day-period-picker-day="${monthDay.day}"]`)?.focus();
  }
}

// while the last day is to be chosen, the day pointed at or focused shows the period it would end
function preview(picker, target) {
  const popover = picker.querySelector("[popover]");
  const period = readPeriod(picker);
  const day = target.closest(DAY);
  if (popover.dataset.step === "end" && day && !day.disabled) {
    const end = { month: Number(popover.dataset.month), day: Number(day.dataset.monthDayPeriodPickerDay) };
    markDays(popover, { start: period.start, end }, period);
  } else {
    markDays(popover, period, period);
  }
}

// the distance a popover hanging from its button moves in while it fades in
const OPENING_DISTANCE = 8;

// the offset a popover hanging from its button moves in from: from its button towards the side it opens to. below the
// button it comes down, above it, when there is no room below, it goes up. ending with the button it goes left,
// starting with it right
export function openingOffset(popover, button) {
  return {
    x: popover.left < button.left ? OPENING_DISTANCE : -OPENING_DISTANCE,
    y: popover.bottom <= button.top ? OPENING_DISTANCE : -OPENING_DISTANCE,
  };
}

// css fades the popover in, where it is placed is known once it is open: a flip to the top is no state css can
// query in every browser. the sheet of a narrow screen has no position area, it slides up with css
function moveIn(picker) {
  const popover = picker.querySelector("[popover]");
  const button = picker.querySelector(":scope > button[popovertarget]");
  const positionArea = getComputedStyle(popover).getPropertyValue("position-area");
  if (positionArea && positionArea !== "none") {
    const { x, y } = openingOffset(popover.getBoundingClientRect(), button.getBoundingClientRect());
    slideFrom(popover, x, y);
  }
}

export function showMonthDayPeriodPickers() {
  for (const picker of document.querySelectorAll(PICKER)) {
    picker.hidden = false;
  }
}

let initialized = false;

export function initMonthDayPeriodPickers() {
  showMonthDayPeriodPickers();
  if (initialized) {
    return;
  }
  initialized = true;

  // beforetoggle does not bubble, it is caught on its way down
  document.addEventListener(
    "beforetoggle",
    (event) => {
      const picker = event.target.closest?.(PICKER);
      if (picker && event.newState === "open" && event.target.matches("[popover]")) {
        open(picker);
      }
    },
    true,
  );

  // like beforetoggle, toggle does not bubble. it is fired once the popover is open and placed
  document.addEventListener(
    "toggle",
    (event) => {
      const picker = event.target.closest?.(PICKER);
      if (picker && event.newState === "open" && event.target.matches("[popover]")) {
        moveIn(picker);
      }
    },
    true,
  );

  document.addEventListener("click", (event) => {
    const picker = event.target.closest?.(PICKER);
    if (!picker) {
      return;
    }
    if (event.target.closest("[data-month-day-period-picker-previous]")) {
      showMonth(picker, -1);
    } else if (event.target.closest("[data-month-day-period-picker-next]")) {
      showMonth(picker, 1);
    } else {
      const day = event.target.closest(DAY);
      if (day) {
        choose(picker, day);
      }
    }
  });

  for (const type of ["pointerover", "focusin"]) {
    document.addEventListener(type, (event) => {
      const picker = event.target.closest?.(`${PICKER} [popover]`)?.closest(PICKER);
      if (picker) {
        preview(picker, event.target);
      }
    });
  }

  document.addEventListener("pointerout", (event) => {
    const picker = event.target.closest?.(`${PICKER} [popover]`)?.closest(PICKER);
    const stillInside = event.relatedTarget && picker?.querySelector("[popover]").contains(event.relatedTarget);
    if (picker && !stillInside) {
      preview(picker, picker);
    }
  });
}
