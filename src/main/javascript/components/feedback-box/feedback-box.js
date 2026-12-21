export class UVFeedbackBox extends HTMLDivElement {
  connectedCallback() {
    // `command="close"` is only a native no-op for non-<dialog> elements (no "command" event is even
    // dispatched), so the close button is wired up manually here instead.
    this.addEventListener("click", (event) => {
      if (event.target.closest("[command='close']")) {
        this.remove();
      }
    });
  }

  remove() {
    // wait for finished transition or a max value
    // THEN remove the element from DOM.

    /**
    @type number
    */
    let duration = 0; // use 0 as fallback

    // computedStyleMap may not be supported -> catch and use default
    try {
      // custom property name must match the CSS, can be controlled via inline style in HTML
      const unparsedValue = this.computedStyleMap().get("--uv-feedback-transition-duration");
      if (unparsedValue) {
        /**
        @type string
        */
        const a = unparsedValue[0];
        // the duration has a unit (e.g. "300ms" or "0.3s") which Number() cannot parse
        // eslint-disable-next-line unicorn/prefer-number-coercion
        duration = a.endsWith("ms") ? Number.parseInt(a) : Number.parseFloat(a) * 1000;
      }
    } catch {
      // ignore, use default
    }

    void this.#fadeOut(duration);
  }

  async #fadeOut(duration) {
    const transitionEnd = new Promise((resolve) => {
      this.addEventListener("transitionend", resolve, { once: true });
    });

    // add css class to start transition
    this.classList.add("uv-feedback-box--fade-out");

    await Promise.race([
      transitionEnd,
      // fallback, despite 'transitionend' should work?
      // add a small delay to let transitionend win the race
      wait(duration + 50),
    ]);
    super.remove();
  }
}

function wait(delay = 0) {
  return new Promise((resolve) => setTimeout(resolve, delay));
}

customElements.define("uv-feedback-box", UVFeedbackBox, { extends: "div" });
