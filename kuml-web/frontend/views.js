// The list of views of a UI model (screens, variants, dialogs).
//
// Three keys: `wanted` is what the user chose, `shown` is the picture on screen, `answered` is the choice the last
// successful render was asked for. Export, file name and zoom always follow the shown picture, never the choice.
// All names come from the script and are only ever set as text.

const VISIBLE_LIMIT_NOTE = (total) =>
  `Showing the first 500 of ${total} views. Further screens and variants: "kuml render --screen" (with "--variant"). ` +
  'Dialogs beyond the limit are only visible after splitting the model.';
const COLLISION_NOTE =
  'Two variants share a file name. "kuml render" refuses to write all images until one is renamed.';

export function createViewList({ panelEl, headingEl, selectEl, noteEl, keepBtn, announce, onChoose, focusEditor }) {
  let wanted = null;
  let wantedLabel = null;
  let shown = null;
  let answered = null;
  let entries = [];
  let total = 0;
  let duplicateKey = false;
  let suffixValue = null;
  let failure = null; // null, 'script' (the script does not render) or 'other' (busy, network, server)
  let signature = '';
  let announcedPending = null;
  let announcedFallback = null;

  const isPending = () => wanted !== null && wanted !== answered;
  const isFallback = () => answered !== null && answered === wanted && shown !== answered;
  const markedKey = () => (isPending() ? wanted : shown);
  const indexOf = (key) => entries.findIndex((entry) => entry.key === key);

  function labelOf(entry) {
    const twice = entries.some((other) => other.screenTitle === entry.screenTitle && other.screenId !== entry.screenId);
    const screen = twice ? `${entry.screenTitle} [${entry.screenId}]` : entry.screenTitle;
    if (entry.kind === 'variant') return `Variant: ${entry.title} (${screen})`;
    if (entry.kind === 'dialog') return `Dialog: ${entry.title} (${screen})`;
    return screen;
  }

  function labelFor(key) {
    const index = indexOf(key);
    if (index >= 0) return labelOf(entries[index]);
    return (key === wanted && wantedLabel) || key || '';
  }

  function rebuild() {
    const next = JSON.stringify(entries.map((e) => [e.key, e.kind, e.screenId, e.screenTitle, e.title]));
    if (next === signature) return;
    signature = next;
    const groups = [];
    let group = null;
    let screenId = null;
    for (const entry of entries) {
      if (group === null || entry.screenId !== screenId) {
        screenId = entry.screenId;
        group = document.createElement('optgroup');
        group.label = entry.screenTitle;
        groups.push(group);
      }
      const option = document.createElement('option');
      option.value = entry.key;
      option.textContent = labelOf(entry);
      group.appendChild(option);
    }
    selectEl.replaceChildren(...groups);
  }

  function pendingText() {
    if (failure === null) return `Updating preview: ${labelFor(wanted)}.`;
    const reason =
      failure === 'script' ? 'will be shown once the script error is fixed' : 'could not be rendered';
    return `${labelFor(wanted)} ${reason}. Shown and exported: ${labelFor(shown)}.`;
  }

  function fallbackText() {
    return `The selected view is no longer in the model. Showing ${labelFor(shown)}.`;
  }

  function paint() {
    const visible = entries.length > 0 && (total > 1 || isFallback() || (isPending() && failure !== null));
    const hadFocus = panelEl.contains(document.activeElement);
    panelEl.hidden = !visible;
    if (!visible) {
      if (hadFocus) focusEditor();
      return;
    }
    rebuild();
    const marked = markedKey();
    selectEl.value = marked ?? '';
    if (indexOf(marked) < 0) selectEl.selectedIndex = -1;
    const position = indexOf(marked) >= 0 ? indexOf(marked) : indexOf(shown);
    headingEl.textContent = position >= 0 ? `Views · ${position + 1} of ${total}` : `Views · ${total}`;
    const notes = [];
    if (isPending()) notes.push(pendingText());
    else if (isFallback()) notes.push(fallbackText());
    if (total > entries.length) notes.push(VISIBLE_LIMIT_NOTE(total));
    if (duplicateKey) notes.push(COLLISION_NOTE);
    noteEl.textContent = notes.join('\n');
    keepBtn.hidden = !isFallback();
  }

  selectEl.addEventListener('change', () => {
    if (!selectEl.value) return;
    wanted = selectEl.value;
    wantedLabel = labelFor(wanted);
    announcedPending = null;
    announcedFallback = null;
    paint();
    onChoose(false);
  });

  keepBtn.addEventListener('click', () => {
    wanted = shown;
    answered = shown;
    wantedLabel = labelFor(shown);
    announcedFallback = null;
    announce(`Keeping ${labelFor(shown)}.`);
    onChoose(true);
    paint();
    if (!panelEl.hidden) selectEl.focus();
    else focusEditor();
  });

  function forget() {
    wanted = null;
    wantedLabel = null;
    answered = null;
    announcedPending = null;
    announcedFallback = null;
  }

  function hide() {
    entries = [];
    total = 0;
    shown = null;
    answered = null;
    duplicateKey = false;
    suffixValue = null;
    failure = null;
    signature = '';
    selectEl.replaceChildren();
    paint();
  }

  return {
    /** A successful render of a UI model; `requested` is the key that was sent with it. */
    update(data, requested) {
      const before = shown;
      entries = data.artefacts;
      total = data.artefactTotal;
      duplicateKey = data.duplicateKey;
      suffixValue = data.fileSuffix;
      shown = data.selectedArtefact;
      answered = requested;
      failure = null;
      announcedPending = null;
      paint();
      if (isFallback()) {
        const pair = `${wanted} ${shown}`;
        if (pair !== announcedFallback) {
          announcedFallback = pair;
          announce(`${fallbackText().slice(0, -1)}, ${indexOf(shown) + 1} of ${total}.`);
        }
      } else {
        announcedFallback = null;
        if (before !== null && before !== shown && !isPending()) {
          announce(`Showing ${labelFor(shown)}, ${indexOf(shown) + 1} of ${total}`);
        }
      }
    },

    /** The render failed: list, choice and picture stay. */
    renderFailed(scriptError) {
      failure = scriptError ? 'script' : 'other';
      paint();
      if (isPending() && entries.length > 0 && announcedPending !== wanted) {
        announcedPending = wanted;
        announce(pendingText());
      }
    },

    /** A new document (example): forget the choice, keep the picture until the next answer. */
    reset() {
      forget();
      paint();
    },

    /** The editor is empty: nothing to list, the choice is kept. */
    hide,

    /** Not a UI model. */
    clear() {
      forget();
      hide();
    },

    requestKey: () => wanted,
    shownKey: () => shown,
    suffix: () => (total > 1 ? suffixValue : null),
  };
}
