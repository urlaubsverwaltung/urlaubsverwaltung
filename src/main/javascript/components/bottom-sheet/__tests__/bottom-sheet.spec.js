import { openerOf, openingOffset } from "../bottom-sheet";

describe("bottom-sheet", () => {
  describe("openingOffset", () => {
    const button = { top: 100, bottom: 140, left: 500, right: 540 };

    it("comes down and goes left below its button, ending with it", () => {
      expect(openingOffset({ top: 144, bottom: 444, left: 200, right: 540 }, button)).toEqual({ x: 8, y: -8 });
    });

    it("goes up above its button, when there is no room below", () => {
      expect(openingOffset({ top: -204, bottom: 96, left: 200, right: 540 }, button)).toEqual({ x: 8, y: 8 });
    });

    it("goes right, starting with its button, when there is no room on the left", () => {
      expect(openingOffset({ top: 144, bottom: 444, left: 500, right: 840 }, button)).toEqual({ x: -8, y: -8 });
    });
  });

  describe("openerOf", () => {
    afterEach(() => {
      document.body.replaceChildren();
    });

    it("is the button outside of the popover, not the one closing it", () => {
      document.body.innerHTML = `
      <button popovertarget="other">other</button>
      <div popover id="sheet" class="popover popover--bottom-sheet">
        <button popovertarget="sheet" popovertargetaction="hide">close</button>
      </div>
      <button popovertarget="sheet">open</button>
    `;

      const actual = openerOf(document.querySelector("#sheet"));

      expect(actual.textContent).toBe("open");
    });
  });
});
