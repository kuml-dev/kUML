// Zoom and pan of the diagram preview.
//
// The zoom state lives here, not on the SVG element, because every render replaces that element. The diagram is
// scaled through `style.width` / `style.height` only, so the SVG source used for downloads stays untouched.

export const ZOOM_STEPS = [0.1, 0.25, 0.5, 0.75, 1, 1.25, 1.5, 2, 3, 4, 6, 8];

const MAX_ZOOM = 8;
const MIN_ZOOM = 0.1;
const EPSILON = 1e-4;
// Horizontal padding of #preview (see app.css), both sides together.
const PREVIEW_PADDING = 24;
const WHEEL_ANNOUNCE_DELAY_MS = 500;

export function createViewport({ previewEl, zoomOutBtn, zoomInBtn, zoomFitBtn, levelEl, announce }) {
  let mode = 'fit'; // 'fit' or a factor, 1 = natural size
  let pan = null;
  let wheelTimer = null;
  let wheelStartFactor = null;

  const svgEl = () => previewEl.querySelector(':scope > svg');

  function naturalSize(svg) {
    const box = svg.viewBox?.baseVal;
    if (box && box.width > 0 && box.height > 0) return { w: box.width, h: box.height };
    const length = (name) => {
      const match = /^\s*(\d*\.?\d+)(px)?\s*$/.exec(svg.getAttribute(name) ?? '');
      return match ? Number(match[1]) : 0;
    };
    const w = length('width');
    const h = length('height');
    return w > 0 && h > 0 ? { w, h } : null;
  }

  /** The zoomable diagram, or null when there is none or its size cannot be determined. */
  function diagram() {
    const svg = svgEl();
    const size = svg ? naturalSize(svg) : null;
    return size ? { svg, size } : null;
  }

  function fitFactor(size) {
    return Math.min(1, Math.max(previewEl.clientWidth - PREVIEW_PADDING, 1) / size.w);
  }

  const minFactor = (size) => Math.min(MIN_ZOOM, fitFactor(size));

  const clamp = (factor, size) => Math.min(MAX_ZOOM, Math.max(minFactor(size), factor));

  function currentFactor() {
    const d = diagram();
    if (!d) return null;
    return mode === 'fit' ? fitFactor(d.size) : clamp(mode, d.size);
  }

  function apply() {
    const d = diagram();
    if (d) {
      const factor = currentFactor();
      d.svg.style.width = `${d.size.w * factor}px`;
      d.svg.style.height = `${d.size.h * factor}px`;
    }
    updateUi();
  }

  function overflows() {
    return previewEl.scrollWidth > previewEl.clientWidth || previewEl.scrollHeight > previewEl.clientHeight;
  }

  function updateUi() {
    const d = diagram();
    const factor = currentFactor();
    let label = '–';
    if (d) {
      const percent = `${Math.round(factor * 100)}%`;
      label = mode === 'fit' ? `Fit (${percent})` : percent;
    }
    levelEl.textContent = label;
    // aria-disabled instead of disabled, so that a focused button keeps the focus at the limit.
    zoomOutBtn.setAttribute('aria-disabled', String(!d || factor <= minFactor(d.size) + EPSILON));
    zoomInBtn.setAttribute('aria-disabled', String(!d || factor >= MAX_ZOOM - EPSILON));
    zoomFitBtn.setAttribute('aria-disabled', String(!d));
    previewEl.classList.toggle('pannable', Boolean(d) && overflows());
  }

  const announceLevel = () => announce(`Zoom ${levelEl.textContent}`);

  function viewCenter() {
    const rect = previewEl.getBoundingClientRect();
    return {
      x: rect.left + previewEl.clientLeft + previewEl.clientWidth / 2,
      y: rect.top + previewEl.clientTop + previewEl.clientHeight / 2,
    };
  }

  /** The only way to change the zoom (buttons, keys, wheel). Returns whether anything changed. */
  function setZoom(target, { anchorX, anchorY, announceNow = false } = {}) {
    const d = diagram();
    if (!d) return false;
    if (target === 'fit') {
      if (mode === 'fit') return false;
    } else if (Math.abs(clamp(target, d.size) - currentFactor()) < EPSILON) {
      return false;
    }

    const center = viewCenter();
    const x = anchorX ?? center.x;
    const y = anchorY ?? center.y;
    const before = d.svg.getBoundingClientRect();
    const u = before.width > 0 ? (x - before.left) / before.width : 0.5;
    const v = before.height > 0 ? (y - before.top) / before.height : 0.5;

    mode = target === 'fit' ? 'fit' : clamp(target, d.size);
    apply();

    // Keep the diagram point under the anchor where it is (auto-margin centring included).
    const after = d.svg.getBoundingClientRect();
    previewEl.scrollLeft += after.left + u * after.width - x;
    previewEl.scrollTop += after.top + v * after.height - y;

    if (announceNow) {
      clearTimeout(wheelTimer);
      wheelStartFactor = null;
      announceLevel();
    }
    return true;
  }

  function stepZoom(direction) {
    const d = diagram();
    if (!d) return;
    const min = minFactor(d.size);
    const steps = [min, ...ZOOM_STEPS.filter((s) => s > min + EPSILON)];
    const factor = currentFactor();
    const next =
      direction > 0
        ? steps.find((s) => s > factor + EPSILON)
        : [...steps].reverse().find((s) => s < factor - EPSILON);
    if (next !== undefined) setZoom(next, { announceNow: true });
  }

  const fit = () => setZoom('fit', { announceNow: true });

  function endPan() {
    if (!pan) return;
    const { pointerId } = pan;
    pan = null;
    previewEl.classList.remove('panning');
    try {
      previewEl.releasePointerCapture(pointerId);
    } catch (_) {
      /* already released */
    }
  }

  zoomOutBtn.addEventListener('click', () => stepZoom(-1));
  zoomInBtn.addEventListener('click', () => stepZoom(1));
  zoomFitBtn.addEventListener('click', fit);

  // Arrow keys, PageUp/PageDown and Tab stay native.
  previewEl.addEventListener('keydown', (e) => {
    if (e.ctrlKey || e.metaKey || e.altKey) return;
    if (e.key === '+' || e.key === '=') stepZoom(1);
    else if (e.key === '-') stepZoom(-1);
    else if (e.key === '0') fit();
    else return;
    e.preventDefault();
  });

  // Ctrl/Cmd + wheel, and trackpad pinch (reported by the browser as a wheel event with ctrlKey).
  previewEl.addEventListener(
    'wheel',
    (e) => {
      if (!(e.ctrlKey || e.metaKey) || !diagram()) return;
      e.preventDefault(); // also at the limits, otherwise the browser zooms the page
      const unit = e.deltaMode === 1 ? 16 : e.deltaMode === 2 ? previewEl.clientHeight : 1;
      const delta = Math.max(-25, Math.min(25, e.deltaY * unit));
      const factor = currentFactor();
      if (!setZoom(factor * Math.exp(-delta * 0.01), { anchorX: e.clientX, anchorY: e.clientY })) return;
      wheelStartFactor ??= factor;
      clearTimeout(wheelTimer);
      wheelTimer = setTimeout(() => {
        const now = currentFactor();
        if (now !== null && Math.abs(now - wheelStartFactor) >= EPSILON) announceLevel();
        wheelStartFactor = null;
      }, WHEEL_ANNOUNCE_DELAY_MS);
    },
    { passive: false },
  );

  // Drag to pan. All exclusions run before preventDefault / setPointerCapture, so that node drag-and-drop, links
  // and the scrollbars keep working.
  previewEl.addEventListener('pointerdown', (e) => {
    if (e.pointerType !== 'mouse' || e.button !== 0) return;
    if (!diagram() || !overflows()) return;
    const rect = previewEl.getBoundingClientRect();
    const x = e.clientX - rect.left - previewEl.clientLeft;
    const y = e.clientY - rect.top - previewEl.clientTop;
    if (x < 0 || x >= previewEl.clientWidth || y < 0 || y >= previewEl.clientHeight) return; // scrollbar
    if (e.target.closest('.kuml-draggable, a')) return;
    e.preventDefault();
    previewEl.focus({ preventScroll: true });
    previewEl.setPointerCapture(e.pointerId);
    previewEl.classList.add('panning');
    pan = {
      pointerId: e.pointerId,
      x: e.clientX,
      y: e.clientY,
      left: previewEl.scrollLeft,
      top: previewEl.scrollTop,
    };
  });
  previewEl.addEventListener('pointermove', (e) => {
    if (!pan || e.pointerId !== pan.pointerId) return;
    previewEl.scrollLeft = pan.left - (e.clientX - pan.x);
    previewEl.scrollTop = pan.top - (e.clientY - pan.y);
  });
  previewEl.addEventListener('pointerup', endPan);
  previewEl.addEventListener('pointercancel', endPan);
  previewEl.addEventListener('lostpointercapture', endPan);

  // The fit factor depends on the width only and `scrollbar-gutter: stable` keeps that width independent of the
  // diagram size, so re-applying here cannot feed back into another resize.
  new ResizeObserver(apply).observe(previewEl);

  function clear() {
    endPan();
    clearTimeout(wheelTimer);
    wheelStartFactor = null;
    mode = 'fit';
    previewEl.scrollLeft = 0;
    previewEl.scrollTop = 0;
    updateUi();
  }

  clear();

  return {
    snapshot: () => ({ left: previewEl.scrollLeft, top: previewEl.scrollTop }),

    /** Re-applies the zoom to a freshly rendered SVG. Must run synchronously after the SVG was inserted. */
    afterRender(snap, { resetView = false } = {}) {
      endPan();
      if (resetView) mode = 'fit';
      apply();
      previewEl.scrollLeft = resetView ? 0 : snap.left;
      previewEl.scrollTop = resetView ? 0 : snap.top;
    },

    clear,
  };
}
