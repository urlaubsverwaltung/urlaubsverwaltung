import { transform } from "esbuild";

/**
 * Compiles the chunks, including the code of npm packages, to the given browser target.
 */
export function esbuild({ target, minify }) {
  return {
    name: "esbuild",
    renderChunk(code) {
      return transform(code, { target, minify, format: "esm", sourcemap: true });
    },
  };
}
