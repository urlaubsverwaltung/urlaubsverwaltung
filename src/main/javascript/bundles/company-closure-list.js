import "../js/common";
import { Idiomorph } from "idiomorph/dist/idiomorph.esm.js";

const frame = document.querySelector("#frame-company-closure-timeline");

// morphs the timeline instead of replacing it: the chosen closure or the "show earlier year" link stays the
// focused element, and the years shown before keep their place, so an earlier year just appears below them.
frame?.addEventListener("turbo:before-frame-render", (event) => {
  event.detail.render = function (currentElement, newElement) {
    Idiomorph.morph(currentElement, newElement.children, { morphStyle: "innerHTML" });
  };
});
