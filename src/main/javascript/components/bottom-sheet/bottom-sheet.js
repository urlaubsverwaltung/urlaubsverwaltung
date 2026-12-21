// a popover that is a bottom sheet on a narrow screen and hangs from its button beside it, `.popover--bottom-sheet` in
// popover.css. css slides the sheet up and fades the popover hanging from its button in. where that one is placed is
// known once it is open: a flip to the top is no state css can query in every browser. this script moves it in from
// its button then.
//
// <button popovertarget="sheet">…</button>
// <div popover id="sheet" class="popover popover--bottom-sheet">…</div>

import { slideFrom } from "../../js/motion";

const BOTTOM_SHEET = ".popover--bottom-sheet";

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

// the button the popover hangs from. a button inside it, the one closing the sheet, targets it as well
export function openerOf(popover) {
  return [...document.querySelectorAll("[popovertarget]")].find(
    (button) => button.getAttribute("popovertarget") === popover.id && !popover.contains(button),
  );
}

// the sheet of a narrow screen has no position area, it slides up with css
function moveIn(popover) {
  const positionArea = getComputedStyle(popover).getPropertyValue("position-area");
  const button = openerOf(popover);
  if (!positionArea || positionArea === "none" || !button) {
    return;
  }
  const { x, y } = openingOffset(popover.getBoundingClientRect(), button.getBoundingClientRect());
  slideFrom(popover, x, y);
}

let isInitialized = false;

export function initBottomSheets() {
  if (isInitialized) {
    return;
  }
  isInitialized = true;

  // toggle does not bubble, it is caught on its way down. it is fired once the popover is open and placed. listening on
  // the document keeps working after the page is morphed
  document.addEventListener(
    "toggle",
    (event) => {
      if (event.newState === "open" && event.target.matches?.(BOTTOM_SHEET)) {
        moveIn(event.target);
      }
    },
    { capture: true },
  );
}
