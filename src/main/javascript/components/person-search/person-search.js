import { pluralCategory } from "../../js/plural-key";

function focusSuggestion(element) {
  element.focus();
  element.closest("li").scrollIntoView({ block: "nearest" });
}

export class PersonSearch extends HTMLElement {
  #cleanup = () => {};
  #popoverVisible = false;

  connectedCallback() {
    let isLoading = false;

    this.addEventListener("submit", () => {
      isLoading = true;
      setTimeout(() => {
        if (isLoading) {
          this.#submitButton.classList.add("button--loading");
        }
      }, 100);
    });

    const handleThisFocusin = () => {
      // trigger empty search to show initial suggestions when input is focused
      if (document.activeElement?.matches("input")) {
        this.#submit();
      }
    };

    // show popover on initial submit.
    // subsequent renders can be ignored since content is updated, not the popover itself.
    const handleFrameRender = (event) => {
      isLoading = false;
      this.#submitButton.classList.remove("button--loading");
      if (!event.target.matches("[id=frame-persons-suggestions]")) {
        return;
      }

      if (!this.#popoverVisible) {
        this.#showSuggestionsPopover();
      }
      this.#announceResultCount();
    };

    // suggestion popover should not be closed
    // when a suggestion link is supposed to be clicked
    let isPointerdownSuggestionLink = false;

    /**
    @param {PointerEvent} event
    */
    const handleGlobalPointerdown = (event) => {
      /**
      @type HTMLElement
      */
      const target = event.target;
      isPointerdownSuggestionLink = Boolean(target.closest("a") && this.contains(target));
    };

    const handleGlobalPointerup = () => {
      isPointerdownSuggestionLink = false;
    };

    /**
    @param {FocusEvent} event
    */
    const handleThisFocusout = (event) => {
      if (!isPointerdownSuggestionLink && !this.contains(event.relatedTarget)) {
        this.#hideSuggestionsPopover();
      }
    };

    const handleThisKeydown = (event) => {
      if (!["ArrowDown", "ArrowUp", "Escape"].includes(event.key)) {
        return;
      }

      const input = this.#searchInput;

      if (event.key === "Escape") {
        event.preventDefault();
        this.#hideSuggestionsPopover();
        input.focus();
        return;
      }

      const suggestions = [...this.querySelectorAll("[data-person-search-suggestion]")];

      if (!this.#popoverVisible || suggestions.length === 0) {
        return;
      }

      event.preventDefault();
      const focusedIndex = suggestions.indexOf(document.activeElement);

      if (event.key === "ArrowDown") {
        if (focusedIndex === -1) {
          focusSuggestion(suggestions[0]);
        } else if (focusedIndex < suggestions.length - 1) {
          focusSuggestion(suggestions[focusedIndex + 1]);
        }
      } else {
        if (focusedIndex === 0) {
          input.focus();
        } else if (focusedIndex > 0) {
          focusSuggestion(suggestions[focusedIndex - 1]);
        }
      }
    };

    this.addEventListener("focusin", handleThisFocusin);
    this.addEventListener("focusout", handleThisFocusout);
    this.addEventListener("keydown", handleThisKeydown);
    document.addEventListener("pointerdown", handleGlobalPointerdown);
    document.addEventListener("pointerup", handleGlobalPointerup);
    document.addEventListener("turbo:frame-render", handleFrameRender);

    this.#cleanup = () => {
      this.removeEventListener("focusin", handleThisFocusin);
      this.removeEventListener("focusout", handleThisFocusout);
      this.removeEventListener("keydown", handleThisKeydown);
      document.removeEventListener("pointerdown", handleGlobalPointerdown);
      document.removeEventListener("pointerup", handleGlobalPointerup);
      document.removeEventListener("turbo:frame-render", handleFrameRender);
    };
  }

  disconnectedCallback() {
    this.#cleanup();
  }

  connectedMoveCallback() {
    // prevent connected/disconnected callbacks to be called when element is moved
  }

  /**
  @type HTMLInputElement
  */
  get #searchInput() {
    return this.querySelector("input[type=search]");
  }

  /**
  @type HTMLButtonElement
  */
  get #submitButton() {
    return this.querySelector("[type=submit]");
  }

  /**
  @type HTMLElement
  */
  get #statusRegion() {
    return this.querySelector("[data-person-search-status]");
  }

  #showSuggestionsPopover() {
    /**
    @type HTMLDialogElement
    */
    const popover = this.querySelector("[popover]");
    popover.showPopover();
    this.#popoverVisible = true;
  }

  #hideSuggestionsPopover() {
    /**
    @type HTMLDialogElement
    */
    const popover = this.querySelector("[popover]");
    popover.hidePopover();
    this.#popoverVisible = false;
    this.#statusRegion.textContent = "";
  }

  #announceResultCount() {
    const count = this.querySelectorAll("[data-person-search-suggestion]").length;

    let message;
    if (count === 0) {
      message = this.dataset.messageNothingFound ?? "";
    } else {
      // two and few exist only in languages that need them, e.g. slovenian
      const forms = {
        one: this.dataset.messageResultsOne,
        two: this.dataset.messageResultsTwo,
        few: this.dataset.messageResultsFew,
      };
      message = (forms[pluralCategory(count)] ?? this.dataset.messageResultsOther ?? "").replace("{0}", () =>
        String(count),
      );
    }

    this.#statusRegion.textContent = message;
  }

  #submit() {
    // always query element, do not memoize it, could be rerendered!
    const form = this.querySelector("form");
    form?.requestSubmit(this.#submitButton);
  }
}

customElements.define("uv-person-search", PersonSearch);
