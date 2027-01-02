// kUML Web UI — bundled ES module, CodeMirror 6
// Provides: editor, live SVG preview, examples/theme/layout dropdowns,
//           SVG and PNG download

import { basicSetup } from 'codemirror';
import { EditorView, keymap } from '@codemirror/view';
import { EditorState } from '@codemirror/state';
import { defaultKeymap } from '@codemirror/commands';
import { oneDark } from '@codemirror/theme-one-dark';
import { createAnnouncer } from './announce.js';
import { createViewport } from './viewport.js';
import { createViewList } from './views.js';

// ── DOM refs ─────────────────────────────────────────────────────────────────
const previewEl = document.getElementById('preview');
const errorBannerEl = document.getElementById('error-banner');
const renderTimeEl = document.getElementById('render-time');
const examplesSelect = document.getElementById('examples-select');
const themeSelect = document.getElementById('theme-select');
const layoutSelect = document.getElementById('layout-select');
const downloadSvgBtn = document.getElementById('download-svg');
const downloadPngBtn = document.getElementById('download-png');
const downloadLatexBtn = document.getElementById('download-latex');
const standaloneToggleEl = document.getElementById('standalone-tex');
const latexHintEl = document.getElementById('latex-hint');
const renderNotesEl = document.getElementById('render-notes');

// ── State ─────────────────────────────────────────────────────────────────────
let lastSvg = null;
let lastLatex = null;
let debounceTimer = null;

// V3.2 Wave 3 — drag-and-drop gesture state. Geometry from the last successful
// SVG render (Wave 2 payload: /api/render → { nodes, grid }).
let currentNodes = []; // NodeBox[]  {id,x,y,w,h}  in viewBox user-space
let currentGrid = null; // GridGeometry|null {cols,rows,cellW,cellH,originX,originY}
let dragController = null; // constructed in init(), used by renderSvg()
// Set when an example is chosen: its first successful render starts at "fit" again.
let pendingViewReset = false;
// Only the answer to the newest render request is applied.
let renderSeq = 0;
// At most one preview render is in flight: the server has only a few render slots (503 beyond that), and an
// outdated request keeps its slot until it is done. The newest wish is rendered after the running one.
let renderInFlight = false;
// A 503 (slots taken by someone else) is retried a few times before it is shown.
let busyTimer = null;
let busyRetries = 0;
const MAX_BUSY_RETRIES = 20;
const RENDER_TIMEOUT_MS = 60_000;

// ── Accessibility and view ────────────────────────────────────────────────────
const announcer = createAnnouncer({
  alertEl: document.getElementById('sr-alert'),
  statusEl: document.getElementById('sr-status'),
});
const viewport = createViewport({
  previewEl,
  zoomOutBtn: document.getElementById('zoom-out'),
  zoomInBtn: document.getElementById('zoom-in'),
  zoomFitBtn: document.getElementById('zoom-fit'),
  levelEl: document.getElementById('zoom-level'),
  announce: (text) => announcer.status(text),
});

const views = createViewList({
  panelEl: document.getElementById('views-panel'),
  headingEl: document.getElementById('views-heading'),
  selectEl: document.getElementById('views'),
  noteEl: document.getElementById('views-note'),
  keepBtn: document.getElementById('views-keep'),
  announce: (text) => announcer.status(text),
  onChoose: (immediately) => {
    clearTimeout(debounceTimer);
    if (immediately) renderSvg();
    else debounceTimer = setTimeout(renderSvg, 150);
  },
  focusEditor: () => editorView.focus(),
});

// Layout warnings and hints of the renderer, collapsed below the preview.
function showNotes(notes, warnings) {
  const all = [...(notes || []), ...(warnings || [])];
  const list = renderNotesEl.querySelector('ul');
  renderNotesEl.hidden = all.length === 0;
  renderNotesEl.querySelector('summary').textContent = all.length === 1 ? '1 warning' : `${all.length} warnings`;
  const items = all.slice(0, 20);
  if (all.length > 20) items.push(`and ${all.length - 20} more`);
  list.replaceChildren(
    ...items.map((text) => {
      const item = document.createElement('li');
      item.textContent = text;
      return item;
    }),
  );
}

// ── Editor ────────────────────────────────────────────────────────────────────
const updateListener = EditorView.updateListener.of((update) => {
  if (update.docChanged) {
    announcer.noteInput();
    scheduleRender();
  }
});

const editorView = new EditorView({
  state: EditorState.create({
    doc: '',
    extensions: [
      basicSetup,
      oneDark,
      keymap.of(defaultKeymap),
      EditorView.contentAttributes.of({ 'aria-label': 'kUML script' }),
      updateListener,
    ],
  }),
  parent: document.getElementById('editor'),
});

// ── Render ────────────────────────────────────────────────────────────────────
function scheduleRender() {
  clearTimeout(debounceTimer);
  debounceTimer = setTimeout(renderSvg, 300);
}

// Nacharbeit 128 — LaTeX availability follows the diagram: the server reports (latexSupported / latexUnsupportedReason)
// whether the rendered diagram has LaTeX output. An unsupported family disables the button and shows the reason as a
// quiet hint; a response without the fields keeps the old behaviour (button active, a refusal shows in the error banner).
function setLatexAvailability(available, reason) {
  downloadLatexBtn.disabled = !available;
  standaloneToggleEl.disabled = !available;
  downloadLatexBtn.title = !available && reason ? reason : '';
  latexHintEl.textContent = !available && reason ? `LaTeX not available: ${reason}` : '';
  latexHintEl.classList.toggle('hidden', available || !reason);
}

async function renderSvg() {
  const seq = ++renderSeq;
  clearTimeout(busyTimer);
  const script = editorView.state.doc.toString().trim();
  if (!script) {
    previewEl.innerHTML = '<em>Type a kUML script to preview...</em>';
    viewport.clear();
    hideErrorBanner();
    lastSvg = null;
    lastLatex = null;
    setLatexAvailability(false, null);
    renderTimeEl.textContent = '';
    currentNodes = [];
    currentGrid = null;
    dragController?.setDraggable(false);
    views.hide();
    showNotes([], []);
    return;
  }

  // The running request starts the newest wish when it is done.
  if (renderInFlight) return;
  renderInFlight = true;
  try {
    await requestRender(seq, script);
  } finally {
    renderInFlight = false;
    if (seq !== renderSeq) renderSvg();
  }
}

async function requestRender(seq, script) {
  // Read at the start, so a later example choice cannot be consumed by this request.
  const exampleReset = pendingViewReset;
  const requested = views.requestKey();
  const theme = themeSelect.value || null;
  const layout = layoutSelect.value || 'auto';

  try {
    const res = await fetch('/api/render', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ script, format: 'svg', theme, layout, artefact: requested }),
      signal: AbortSignal.timeout(RENDER_TIMEOUT_MS),
    });
    if (seq !== renderSeq) return;
    if (res.status === 503 && busyRetries < MAX_BUSY_RETRIES) {
      busyRetries += 1;
      busyTimer = setTimeout(renderSvg, Math.min(250 * busyRetries, 2000));
      return;
    }
    busyRetries = 0;

    const data = await res.json();
    if (seq !== renderSeq) return;

    if (data.ok && data.svg) {
      // Switching to another view starts at "fit" again, typing keeps the zoom.
      const switched = views.shownKey() !== null && views.shownKey() !== (data.selectedArtefact ?? null);
      const resetView = exampleReset || switched;
      lastSvg = data.svg;
      const snap = viewport.snapshot();
      previewEl.innerHTML = data.svg;
      viewport.afterRender(snap, { resetView });
      if (exampleReset) pendingViewReset = false;
      if (data.artefacts?.length) views.update(data, requested);
      else views.clear();
      showNotes(data.notes, data.warnings);
      hideErrorBanner();
      renderTimeEl.textContent = `Rendered in ${data.durationMs}ms`;
      setLatexAvailability(data.latexSupported !== false, data.latexUnsupportedReason);
      currentNodes = data.nodes || [];
      currentGrid = data.grid || null;
      dragController?.setDraggable(currentGrid !== null);
      if (currentGrid !== null) dragController?.decorate();
    } else {
      // Only a 422 says that the script itself is at fault.
      views.renderFailed(res.status === 422);
      showRenderError(data.error || 'Unknown error');
      renderTimeEl.textContent = '';
      setLatexAvailability(false, null);
      currentNodes = [];
      currentGrid = null;
      dragController?.setDraggable(false);
    }
  } catch (err) {
    if (seq !== renderSeq) return;
    views.renderFailed(false);
    showRenderError(`Network error: ${err.message}`);
    renderTimeEl.textContent = '';
    currentNodes = [];
    currentGrid = null;
    dragController?.setDraggable(false);
  }
}

// ── Error banner ──────────────────────────────────────────────────────────────
// The banner shows errors immediately; the announcer decides when a screen reader hears them.
let dropErrorTimer = null;

function resetDropState() {
  clearTimeout(dropErrorTimer);
  errorBannerEl.classList.remove('drop-error');
}

function showBanner(msg) {
  errorBannerEl.textContent = msg;
  errorBannerEl.classList.remove('hidden');
}

function emptyBanner() {
  errorBannerEl.textContent = '';
  errorBannerEl.classList.add('hidden');
}

/** The script does not render. */
function showRenderError(msg) {
  resetDropState();
  showBanner(msg);
  announcer.renderError(msg);
}

/** A user action (download) failed. */
function showActionError(msg) {
  resetDropState();
  showBanner(msg);
  announcer.actionError(msg);
}

/** Successful render or empty editor. */
function hideErrorBanner() {
  resetDropState();
  emptyBanner();
  announcer.renderOk();
}

// Drop errors (non-UML diagram, occupied cell, unknown/relationship target) are
// transient user-action feedback, not a persistent render failure — show the
// server's exact message in an amber banner that auto-clears. Safe to reuse the
// render banner element: a drop only happens on an already-successfully-rendered
// class diagram, so no render error is competing for it.
function showDropError(msg) {
  showActionError(msg);
  errorBannerEl.classList.add('drop-error');
  dropErrorTimer = setTimeout(() => {
    resetDropState();
    emptyBanner();
    announcer.clearAlert();
  }, 4000);
}

// ── Load examples ─────────────────────────────────────────────────────────────
async function loadExamples() {
  try {
    const res = await fetch('/api/examples');
    const data = await res.json();
    for (const example of data.examples) {
      const opt = document.createElement('option');
      opt.value = example.name;
      opt.textContent = example.title;
      examplesSelect.appendChild(opt);
    }
  } catch (err) {
    console.warn('Failed to load examples:', err);
  }
}

examplesSelect.addEventListener('change', async () => {
  const name = examplesSelect.value;
  if (!name) return;
  try {
    const res = await fetch(`/api/examples/${name}`);
    if (res.ok) {
      const source = await res.text();
      pendingViewReset = true; // before dispatch, which schedules the render
      views.reset();
      editorView.dispatch({
        changes: { from: 0, to: editorView.state.doc.length, insert: source },
      });
      scheduleRender();
    }
  } catch (err) {
    console.warn('Failed to load example:', err);
  }
  examplesSelect.value = '';
});

// ── Load themes ───────────────────────────────────────────────────────────────
async function loadThemes() {
  try {
    const res = await fetch('/api/themes');
    const data = await res.json();
    for (const theme of data.themes) {
      const opt = document.createElement('option');
      opt.value = theme;
      opt.textContent = `Theme: ${theme}`;
      themeSelect.appendChild(opt);
    }
  } catch (err) {
    console.warn('Failed to load themes:', err);
  }
}

themeSelect.addEventListener('change', scheduleRender);
layoutSelect.addEventListener('change', scheduleRender);

// A UI model with several views writes the shown one into the file name.
const downloadName = (suffix, extension) => (suffix ? `diagram.${suffix}.${extension}` : `diagram.${extension}`);

// ── SVG Download ──────────────────────────────────────────────────────────────
downloadSvgBtn.addEventListener('click', () => {
  if (!lastSvg) return;
  const blob = new Blob([lastSvg], { type: 'image/svg+xml' });
  triggerDownload(blob, downloadName(views.suffix(), 'svg'));
});

// ── PNG Download ──────────────────────────────────────────────────────────────
downloadPngBtn.addEventListener('click', async () => {
  const script = editorView.state.doc.toString().trim();
  if (!script) return;

  const theme = themeSelect.value || null;
  const layout = layoutSelect.value || 'auto';

  try {
    const res = await fetch('/api/render', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ script, format: 'png', theme, layout, artefact: views.shownKey() }),
    });
    const data = await res.json();
    if (data.ok && data.pngBase64) {
      const binary = atob(data.pngBase64);
      const bytes = new Uint8Array(binary.length);
      for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
      const blob = new Blob([bytes], { type: 'image/png' });
      triggerDownload(blob, downloadName(data.artefactTotal > 1 ? data.fileSuffix : null, 'png'));
    } else {
      showActionError(data.error || 'PNG render failed');
    }
  } catch (err) {
    showActionError(`PNG download error: ${err.message}`);
  }
});

// ── LaTeX Download ────────────────────────────────────────────────────────────
downloadLatexBtn.addEventListener('click', async () => {
  const script = editorView.state.doc.toString().trim();
  if (!script) return;

  const theme = themeSelect.value || null;
  const layout = layoutSelect.value || 'auto';
  const standaloneTex = standaloneToggleEl.checked;

  try {
    const res = await fetch('/api/render', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ script, format: 'latex', theme, layout, standaloneTex }),
    });
    const data = await res.json();
    if (data.ok && data.latex) {
      lastLatex = data.latex;
      const blob = new Blob([lastLatex], { type: 'text/x-tex;charset=utf-8' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url; a.download = 'diagram.tex';
      a.click(); URL.revokeObjectURL(url);
    } else {
      showActionError(data.error || 'LaTeX render failed');
    }
  } catch (err) {
    showActionError(`LaTeX download error: ${err.message}`);
  }
});

function triggerDownload(blob, filename) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}

// ── Drag-and-drop gesture (V3.2 Wave 3) ────────────────────────────────────────
// Maps a client (screen) coordinate to SVG root/viewBox user-space, cancelling
// the scaling applied by the preview zoom (see viewport.js). All hit-testing
// and cell math below happens in user units so it matches NodeBox/GridGeometry
// (both come from the same /api/render response — see Wave 2 payload).
function clientToUser(svg, clientX, clientY) {
  const ctm = svg.getScreenCTM();
  if (!ctm) return null;
  return new DOMPoint(clientX, clientY).matrixTransform(ctm.inverse());
}

// Mirror of dev.kuml.web.layout.GridCellResolver (server-side, authoritative,
// tested by GridCellResolverTest). Keep both in sync — floor into the containing
// cell, clamp to [0, count-1]; a degenerate (<=0) cell extent collapses to 0.
function resolveAxis(origin, cellExtent, count, pos) {
  if (cellExtent <= 0) return 0;
  const idx = Math.floor((pos - origin) / cellExtent);
  return Math.max(0, Math.min(idx, Math.max(count - 1, 0)));
}

function resolveCell(grid, xUser, yUser) {
  return {
    col: resolveAxis(grid.originX, grid.cellW, grid.cols, xUser),
    row: resolveAxis(grid.originY, grid.cellH, grid.rows, yUser),
  };
}

// Absolute user-space bounds of grid cell (col,row) — inverse of resolveAxis.
function cellBounds(grid, col, row) {
  return {
    x: grid.originX + col * grid.cellW,
    y: grid.originY + row * grid.cellH,
    w: grid.cellW,
    h: grid.cellH,
  };
}

// True if some node OTHER than draggedId has its center in (col,row) — mirrors
// LayoutHintService's server-side collision check so the highlight can pre-warn
// (red) before the drop round-trips and the server rejects it.
function cellOccupied(grid, nodes, draggedId, col, row) {
  return nodes.some((n) => {
    if (n.id === draggedId) return false;
    const c = resolveCell(grid, n.x + n.w / 2, n.y + n.h / 2);
    return c.col === col && c.row === row;
  });
}

class DragController {
  constructor({ container, getNodes, getGrid, onDrop }) {
    this.container = container; // #preview (never re-created, survives innerHTML swaps)
    this.getNodes = getNodes; // () => currentNodes
    this.getGrid = getGrid; // () => currentGrid
    this.onDrop = onDrop; // (id, col, row) => Promise<void>
    this.drag = null; // active-drag state or null
    this.cellEl = null; // lazily-created SVG <rect> for the snap-preview highlight
    container.addEventListener('pointerdown', this.onDown.bind(this));
    container.addEventListener('pointermove', this.onMove.bind(this));
    container.addEventListener('pointerup', this.onUp.bind(this));
    container.addEventListener('pointercancel', this.onCancel.bind(this));
  }

  setDraggable(enabled) {
    this.container.classList.toggle('drag-enabled', enabled);
    // A failed render keeps the old SVG: untag its nodes, so that they can be used to pan again.
    if (!enabled) {
      this.container.querySelectorAll('.kuml-draggable').forEach((g) => g.classList.remove('kuml-draggable'));
    }
  }

  // Tags exactly the currently-draggable node groups (membership in currentNodes)
  // with .kuml-draggable so CSS can afford grab/hover only on real nodes — never
  // the diagram frame or edges, and including nested package-member nodes that a
  // structural `#nodes > g[id]` selector would miss. Re-run every render because
  // innerHTML replacement drops the previous tags.
  decorate() {
    const svg = this.container.querySelector('svg');
    if (!svg) return;
    const ids = new Set(this.getNodes().map((n) => n.id));
    svg.querySelectorAll('#nodes g[id]').forEach((g) => {
      g.classList.toggle('kuml-draggable', ids.has(g.id));
    });
  }

  showCell(grid, col, row, occupied) {
    const svg = this.container.querySelector('svg');
    if (!svg) return;
    if (!this.cellEl) {
      this.cellEl = document.createElementNS('http://www.w3.org/2000/svg', 'rect');
      this.cellEl.setAttribute('class', 'kuml-drag-cell');
    }
    if (this.cellEl.parentNode !== svg) svg.insertBefore(this.cellEl, svg.firstChild);
    const b = cellBounds(grid, col, row);
    this.cellEl.setAttribute('x', b.x);
    this.cellEl.setAttribute('y', b.y);
    this.cellEl.setAttribute('width', b.w);
    this.cellEl.setAttribute('height', b.h);
    this.cellEl.classList.toggle('occupied', occupied);
  }

  hideCell() {
    this.cellEl?.remove();
  }

  cleanupDrag(pointerId) {
    this.container.classList.remove('kuml-dragging');
    this.hideCell();
    try {
      this.container.releasePointerCapture(pointerId);
    } catch (_) {
      /* already released */
    }
  }

  onDown(e) {
    if (e.button !== 0) return; // ignore non-primary buttons
    const grid = this.getGrid();
    if (!grid) return; // non-class diagram → no drag
    const svg = this.container.querySelector('svg');
    if (!svg) return;
    const g = e.target.closest('g[id]');
    if (!g) return;
    const id = g.id; // DOM already un-escaped &apos;/&amp;/etc.
    const node = this.getNodes().find((n) => n.id === id);
    if (!node) return; // excludes structural #nodes/#edges groups and edges
    const start = clientToUser(svg, e.clientX, e.clientY);
    if (!start) return;

    const ghost = g.cloneNode(true);
    ghost.removeAttribute('id');
    ghost.style.pointerEvents = 'none';
    ghost.classList.add('kuml-drag-ghost');
    ghost.setAttribute('transform', `translate(${node.x},${node.y})`);
    svg.appendChild(ghost); // parent = root → NodeBox coords apply directly
    g.classList.add('kuml-drag-source'); // dim the original

    this.drag = { pointerId: e.pointerId, svg, node, start, ghost, source: g, dx: 0, dy: 0 };
    this.container.setPointerCapture(e.pointerId);
    this.container.classList.add('kuml-dragging');
    e.preventDefault();
  }

  onMove(e) {
    const d = this.drag;
    if (!d || e.pointerId !== d.pointerId) return;
    const cur = clientToUser(d.svg, e.clientX, e.clientY);
    if (!cur) return;
    const dx = cur.x - d.start.x;
    const dy = cur.y - d.start.y;
    d.ghost.setAttribute('transform', `translate(${d.node.x + dx},${d.node.y + dy})`);
    d.dx = dx;
    d.dy = dy;

    const grid = this.getGrid();
    if (grid) {
      const cx = d.node.x + d.node.w / 2 + dx;
      const cy = d.node.y + d.node.h / 2 + dy;
      const { col, row } = resolveCell(grid, cx, cy);
      const src = resolveCell(grid, d.node.x + d.node.w / 2, d.node.y + d.node.h / 2);
      if (col === src.col && row === src.row) {
        this.hideCell(); // back on origin cell → no-op, hide the preview
      } else {
        this.showCell(grid, col, row, cellOccupied(grid, this.getNodes(), d.node.id, col, row));
      }
    }
  }

  async onUp(e) {
    const d = this.drag;
    if (!d || e.pointerId !== d.pointerId) return;
    this.drag = null;
    const { node, source, ghost, dx, dy } = d;

    const grid = this.getGrid();
    ghost.remove();
    source.classList.remove('kuml-drag-source');
    this.cleanupDrag(e.pointerId);

    if (!grid) return; // grid vanished mid-drag (e.g. doc changed) — abort quietly

    // Resolve target cell from the node's *center* (not the raw cursor), so
    // the whole box snaps predictably regardless of where inside it the user
    // grabbed.
    const cx = node.x + node.w / 2 + dx;
    const cy = node.y + node.h / 2 + dy;
    const { col, row } = resolveCell(grid, cx, cy);

    // Skip the round-trip if the node did not actually move to a new cell.
    const currentCell = resolveCell(grid, node.x + node.w / 2, node.y + node.h / 2);
    if (currentCell.col === col && currentCell.row === row) return;

    await this.onDrop(node.id, col, row);
  }

  onCancel(e) {
    const d = this.drag;
    if (!d || e.pointerId !== d.pointerId) return;
    this.drag = null;
    d.ghost.remove();
    d.source.classList.remove('kuml-drag-source');
    this.cleanupDrag(e.pointerId);
  }
}

// Posts the resolved (elementId, col, row) drop to /api/layout/hint and, on
// success, replaces the editor doc with the returned re-parseable script. The
// client always sends its *current full editor text* as `script` — the
// stateless-server contract — never a cached server model. On failure the
// editor document is left untouched and the error banner is shown.
async function applyLayoutDrop(id, col, row) {
  const script = editorView.state.doc.toString();
  try {
    const res = await fetch('/api/layout/hint', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ script, elementId: id, col, row }),
    });
    const data = await res.json();
    if (res.ok && data.ok && data.script) {
      // Full-document replace as a single history-tracked transaction (default
      // addToHistory) → Cmd/Ctrl-Z reverts the drop in one step and re-renders
      // via the updateListener. Undo is CodeMirror's (basicSetup history), not a
      // hand-rolled stack. Verified manually — see Wave 4 checklist.
      editorView.dispatch({
        changes: { from: 0, to: editorView.state.doc.length, insert: data.script },
      });
      // docChanged → existing updateListener → scheduleRender() → /api/render
      // refreshes currentNodes/currentGrid for the next drag. No manual call needed.
    } else {
      showDropError(data.error || 'Layout hint failed');
    }
  } catch (err) {
    showDropError(`Layout hint error: ${err.message}`);
  }
}

// ── Init ──────────────────────────────────────────────────────────────────────
(async function init() {
  dragController = new DragController({
    container: previewEl,
    getNodes: () => currentNodes,
    getGrid: () => currentGrid,
    onDrop: applyLayoutDrop,
  });
  await Promise.all([loadExamples(), loadThemes()]);
})();
