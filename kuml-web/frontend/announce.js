// Screen-reader announcements for the kUML Web editor.
//
// `alertEl` (role="alert") carries errors, `statusEl` (role="status") carries zoom changes. Both are permanently in
// the DOM and visually hidden, so assistive technology is already watching them when the first text arrives.
export function createAnnouncer({ alertEl, statusEl, quietMs = 1200 }) {
  let lastInput = -Infinity;
  let renderTimer = null;
  let actionTimer = null;
  // The render error that was actually written to the alert region (never merely scheduled).
  let lastRenderMsg = null;

  return {
    /** The script was edited: hold back a pending render announcement until the user pauses again. */
    noteInput() {
      lastInput = performance.now();
      clearTimeout(renderTimer);
    },

    /** A render failed. Announced after a typing pause, and only if the message is new. */
    renderError(msg) {
      clearTimeout(renderTimer);
      if (msg === lastRenderMsg) return;
      const delay = Math.max(0, quietMs - (performance.now() - lastInput));
      renderTimer = setTimeout(() => {
        alertEl.textContent = msg;
        lastRenderMsg = msg;
      }, delay);
    },

    /** A render succeeded (or the editor is empty): forget the last error. */
    renderOk() {
      clearTimeout(renderTimer);
      clearTimeout(actionTimer);
      alertEl.textContent = '';
      lastRenderMsg = null;
    },

    /** A user action (download, layout drop) failed. Announced every time, also when the message repeats. */
    actionError(msg) {
      clearTimeout(actionTimer);
      alertEl.textContent = '';
      actionTimer = setTimeout(() => {
        alertEl.textContent = msg;
      }, 100);
    },

    clearAlert() {
      clearTimeout(actionTimer);
      alertEl.textContent = '';
    },

    status(text) {
      statusEl.textContent = text;
    },
  };
}
