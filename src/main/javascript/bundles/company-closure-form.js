import "../js/common";
import { createDatepicker, morphKeepingDatepickers } from "../components/datepicker";
import "../components/back-button";
import { initBottomSheets } from "../components/bottom-sheet";
import { initMonthDayPeriodPickers, showMonthDayPeriodPickers } from "../components/month-day-period-picker";

// the form is submitted with turbo. an invalid form comes back by a redirect to its own url and is morphed into
// the page, so the datepicker and the listeners of the page stay alive.
document.addEventListener("turbo:before-render", function (event) {
  event.detail.render = morphKeepingDatepickers;
});

// company closures apply to everybody, so the datepicker shows no absences of a person. the edit form has one
// "valid from" per planned version besides the one of a new version.
const validFromInputs = document.querySelectorAll("[data-company-closure-valid-from]");
await Promise.all(
  [...validFromInputs].map((input) => createDatepicker(`#${CSS.escape(input.id)}`, { getPersonId: () => {} })),
);

// a closure of several days closes whole days only, the half days are offered for a single day. the day lengths of a
// period are marked with the path of its field. listening on the document keeps working after the page is morphed.
function offerHalfDaysForSingleDay(period) {
  const path = period.dataset.companyClosurePeriod;
  const dayLengths = document.querySelector(`[data-company-closure-day-length="${CSS.escape(path)}"]`);
  const [startDay, startMonth, endDay, endMonth] = [...period.querySelectorAll("input")].map((input) =>
    Number(input.value.trim()),
  );
  const isSeveralDays = endDay > 0 && endMonth > 0 && (startDay !== endDay || startMonth !== endMonth);
  for (const halfDay of dayLengths.querySelectorAll("[data-half-day]")) {
    halfDay.hidden = isSeveralDays;
    const radio = halfDay.querySelector("input");
    if (isSeveralDays && radio.checked) {
      dayLengths.querySelector('input[value="FULL"]').checked = true;
    }
  }
}

function offerHalfDaysOfAllPeriods() {
  for (const period of document.querySelectorAll("[data-company-closure-period]")) {
    offerHalfDaysForSingleDay(period);
  }
}

document.addEventListener("input", (event) => {
  const period = event.target.closest("[data-company-closure-period]");
  if (period) {
    offerHalfDaysForSingleDay(period);
  }
});
document.addEventListener("turbo:render", offerHalfDaysOfAllPeriods);
offerHalfDaysOfAllPeriods();

// the start and the end of a period can be picked from a month as well, in a bottom sheet. a morph renders them hidden
// again.
initBottomSheets();
initMonthDayPeriodPickers();
document.addEventListener("turbo:render", showMonthDayPeriodPickers);

// like the impact of a blackout period, the persons with too few vacation days for the closure of the form are shown
// while it is filled in, without the persons excluded from it. the frame is looked up each time, the page may have been morphed. after a save turbo renders
// the list page, these listeners stay and find no frame.
function loadImpact(changedDate) {
  const frame = document.querySelector("[data-company-closure-impact]");
  if (!frame) {
    return;
  }
  const parameters = new URLSearchParams(new FormData(frame.closest("form")));
  // the csrf token must not end up in a url
  parameters.delete("_csrf");
  if (changedDate) {
    // duet-date-picker renders the new value into its hidden input only after the event
    parameters.set(changedDate.name, changedDate.value);
  }
  frame.setAttribute("src", `${frame.dataset.src}?${parameters}`);
}

document.addEventListener("change", (event) => {
  // a date is taken from the duetChange event, its hidden input still holds the old value on change. the names do not
  // change the impact, reloading it would close the entries opened right after entering a name.
  // neither does the search for persons to exclude, only choosing one does.
  if (
    !event.target.closest("duet-date-picker") &&
    !event.target.name?.startsWith("names[") &&
    event.target.name !== "excludedPersonQuery"
  ) {
    loadImpact();
  }
});

// the search for persons to exclude runs while typing. enter would submit the form with its default button and save
// the closure, it runs the search instead.
document.addEventListener("keydown", (event) => {
  if (event.key === "Enter" && event.target.name === "excludedPersonQuery") {
    event.preventDefault();
    document.querySelector("#excluded-person-search-submit")?.click();
  }
});
document.addEventListener("duetChange", (event) =>
  loadImpact({ name: event.target.getAttribute("name"), value: event.detail.value }),
);
document.addEventListener("turbo:render", () => loadImpact());

// the entries with enough vacation days are most of the persons, they are collapsed and loaded once they are shown.
// toggle does not bubble, it is caught on its way down.
document.addEventListener(
  "toggle",
  (event) => {
    const frame = event.target.querySelector?.("[data-company-closure-impact-sufficient]");
    if (frame && event.target.open && !frame.hasAttribute("src")) {
      frame.setAttribute("src", frame.dataset.src);
    }
  },
  { capture: true },
);
loadImpact();
