import globals from "globals";
import pluginJs from "@eslint/js";
import eslintPluginUnicorn from "eslint-plugin-unicorn";

export default [
  pluginJs.configs.recommended,
  eslintPluginUnicorn.configs.recommended,
  {
    languageOptions: {
      globals: {
        ...globals.browser,
        Urlaubsverwaltung: true,
      },
    },
    rules: {
      "no-restricted-globals": [
        "error",
        {
          name: "fetch",
          message: "Use 'js/fetch' instead.",
        },
      ],
      "no-restricted-imports": [
        "error",
        {
          name: "date-fns",
          importNames: ["format", "parse", "start-of-week"],
          message: "Please use our custom functions from 'lib/date-fns' instead.",
        },
        {
          name: "fetch",
          importNames: ["format", "parse", "start-of-week"],
          message: "Please use our custom functions from 'lib/date-fns' instead.",
        },
      ],

      // public methods (e.g. custom element lifecycle callbacks) before private helpers
      "unicorn/consistent-class-member-order": [
        "error",
        {
          order: [
            "static-field",
            "static-block",
            "static-method",
            "private-field",
            "public-field",
            "constructor",
            "public-method",
            "private-method",
          ],
        },
      ],
      // application is a term of the domain (leave application), not an abbreviation of app
      "unicorn/name-replacements": ["error", { replacements: { application: false, applications: false } }],
      // module-level state in single-instance browser scripts is intended
      "unicorn/no-top-level-assignment-in-function": "off",
      // getHTML() is not supported by jsdom and setHTML() is not baseline yet
      "unicorn/prefer-dom-node-html-methods": "off",
      "unicorn/no-fn-reference-in-iterator": "off",
      "unicorn/prefer-reflect-apply": "off",
      /* our webpack build cannot handle top-level-await atm */
      "unicorn/prefer-top-level-await": "off",
    },
  },
  {
    files: ["**/*.spec.js", "**/*.test.js"],
    languageOptions: {
      globals: globals.vitest,
    },
    rules: {
      "no-restricted-imports": "off",
      "unicorn/consistent-function-scoping": "off",
    },
  },
  {
    files: [
      "rollup.config.mjs",
      "rollup-plugin-assets-manifest.mjs",
      "eslint.config.mjs",
      "postcss.config.js",
      "vitest.config.mjs",
      "playwright.config.mjs",
      "src/test/visual/**/*.mjs",
    ],
    languageOptions: {
      globals: globals.node,
    },
  },
];
