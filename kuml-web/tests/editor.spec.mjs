import { expect, test } from '@playwright/test';

test('editor accepts kUML and renders without a CodeMirror extension error', async ({ page }) => {
  const pageErrors = [];
  page.on('pageerror', (error) => pageErrors.push(error.message));

  await page.goto('/');

  const editor = page.locator('#editor .cm-content');
  try {
    await expect(editor).toBeVisible();
  } catch (error) {
    const browserErrors = pageErrors.length === 0 ? '(none captured)' : pageErrors.join('\n');
    throw new Error(
      `CodeMirror editor did not initialize.\nBrowser page errors:\n${browserErrors}\n\nOriginal assertion:\n${error.message}`,
    );
  }

  await editor.click();
  // The first render compiles a script in a cold worker and can take longer than the default expect timeout.
  const rendered = page.waitForResponse((r) => r.url().endsWith('/api/render') && r.request().method() === 'POST');
  await page.keyboard.insertText(`
    classDiagram(name = "Smoke") {
      classOf(name = "Alpha")
    }
  `);
  await rendered;

  await expect(page.locator('#preview svg')).toBeVisible();
  expect(pageErrors.join('\n')).not.toContain('Unrecognized extension value in extension set');
});

// ── Accessibility, zoom and pan (wave W1) ────────────────────────────────────

const DIAGRAM = `
classDiagram(name = "Zoom") {
  val alpha = classOf(name = "Alpha")
  val beta = classOf(name = "Beta")
  val gamma = classOf(name = "Gamma")
  association(source = alpha, target = beta)
  association(source = alpha, target = gamma)
}
`;

const editorOf = (page) => page.getByRole('textbox', { name: 'kUML script' });
const previewOf = (page) => page.getByTestId('kuml-preview');
const svgOf = (page) => previewOf(page).locator(':scope > svg');
const svgWidth = (page) => svgOf(page).evaluate((svg) => svg.getBoundingClientRect().width);

async function setScript(page, script) {
  await editorOf(page).click();
  await page.keyboard.press('ControlOrMeta+a');
  await page.keyboard.insertText(script);
}

/** Renders `script` through the real server and returns the response body. */
async function renderScript(page, script = DIAGRAM) {
  const response = page.waitForResponse((r) => r.url().endsWith('/api/render') && r.request().method() === 'POST');
  await setScript(page, script);
  const data = await (await response).json();
  await expect(svgOf(page)).toBeVisible();
  return data;
}

async function zoomToMaximum(page) {
  const zoomIn = page.getByTestId('zoom-in');
  for (let i = 0; i < 20 && (await zoomIn.getAttribute('aria-disabled')) !== 'true'; i++) await zoomIn.click();
  await expect(zoomIn).toHaveAttribute('aria-disabled', 'true');
}

/** Outline (or, for the editor, ::after border) of the focused element and its contrast to the background. */
function focusIndicator() {
  const el = document.activeElement;
  const editor = el.closest('.cm-editor');
  const rgba = (value) => value.match(/[\d.]+/g).map(Number);
  const background = (start) => {
    for (let node = start; node; node = node.parentElement) {
      const color = rgba(getComputedStyle(node).backgroundColor);
      if (color.length === 3 || color[3] > 0) return color;
    }
    return [255, 255, 255];
  };
  const luminance = ([r, g, b]) => {
    const [x, y, z] = [r, g, b].map((c) => (c / 255 <= 0.04045 ? c / 255 / 12.92 : ((c / 255 + 0.055) / 1.055) ** 2.4));
    return 0.2126 * x + 0.7152 * y + 0.0722 * z;
  };
  let style;
  let width;
  let color;
  let behind;
  if (editor) {
    const after = getComputedStyle(editor, '::after');
    [style, width, color, behind] = [after.borderTopStyle, after.borderTopWidth, after.borderTopColor, background(editor)];
  } else {
    const own = getComputedStyle(el);
    [style, width, color] = [own.outlineStyle, own.outlineWidth, own.outlineColor];
    behind = background(parseFloat(own.outlineOffset) < 0 ? el : el.parentElement);
  }
  const [hi, lo] = [luminance(rgba(color)), luminance(behind)].sort((a, b) => b - a);
  return {
    key: editor ? 'editor' : el.id || el.tagName.toLowerCase(),
    style,
    width: parseFloat(width),
    contrast: (hi + 0.05) / (lo + 0.05),
  };
}

async function tabThrough(page, stops, seen, testInfo) {
  await page.locator('header h1').click();
  for (let i = 0; i < stops; i++) {
    await page.keyboard.press('Tab');
    // CodeMirror sets its focus class a few milliseconds after the focus event.
    if (await page.evaluate(() => Boolean(document.activeElement.closest('.cm-editor')))) {
      await expect(page.locator('.cm-editor')).toHaveClass(/cm-focused/);
    }
    const indicator = await page.evaluate(focusIndicator);
    if (indicator.key === 'body') continue;
    expect(indicator.style, `${indicator.key} outline style`).toBe('solid');
    expect(indicator.width, `${indicator.key} outline width`).toBeGreaterThanOrEqual(2);
    expect(indicator.contrast, `${indicator.key} outline contrast`).toBeGreaterThanOrEqual(3);
    if (!seen.has(indicator.key)) await page.screenshot({ path: testInfo.outputPath(`focus-${indicator.key}.png`) });
    seen.add(indicator.key);
  }
}

test('every control shows a visible focus indicator', async ({ page }, testInfo) => {
  await page.goto('/');
  await renderScript(page);
  const seen = new Set();
  await tabThrough(page, 13, seen, testInfo);

  await setScript(page, 'this is not kUML');
  await expect(page.getByTestId('error-panel')).toBeVisible();
  await tabThrough(page, 14, seen, testInfo);

  expect([...seen]).toEqual(
    expect.arrayContaining([
      'examples-select', 'theme-select', 'layout-select', 'download-svg', 'download-png', 'download-latex',
      'standalone-tex', 'editor', 'zoom-out', 'zoom-in', 'zoom-fit', 'preview', 'error-banner',
    ]),
  );
});

test('drop-downs and script editor have accessible names', async ({ page }) => {
  await page.goto('/');
  for (const name of ['Examples', 'Theme', 'Layout']) {
    await expect(page.getByRole('combobox', { name, exact: true })).toBeVisible();
  }
  await expect(editorOf(page)).toBeVisible();
});

test('errors are announced once, after a typing pause', async ({ page }) => {
  let state = 'error';
  let message = 'first failure';
  await page.route('**/api/render', async (route) => {
    if (state === 'abort') return route.abort();
    if (state === 'ok') {
      return route.fulfill({
        json: {
          ok: true,
          format: 'svg',
          svg: '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 50" width="100" height="50"></svg>',
          durationMs: 1,
        },
      });
    }
    return route.fulfill({ status: 422, json: { ok: false, error: message } });
  });
  await page.goto('/');
  await expect(page.getByTestId('theme-select').locator('option')).not.toHaveCount(1);
  const announcer = page.getByTestId('error-announcer');
  await expect(announcer).toHaveAttribute('role', 'alert');
  await expect(announcer).toHaveText('');
  await page.evaluate(() => {
    window.__alerts = [];
    const region = document.getElementById('sr-alert');
    new MutationObserver(() => {
      if (region.textContent) window.__alerts.push(region.textContent);
    }).observe(region, { childList: true, characterData: true, subtree: true });
  });
  const alerts = () => page.evaluate(() => window.__alerts);
  const banner = page.getByTestId('error-panel');
  const settle = () => page.waitForTimeout(1900);

  // Keep typing before the pause is over, same message: exactly one announcement.
  await setScript(page, 'a');
  await expect(banner).toHaveText('first failure');
  await page.waitForTimeout(500);
  await page.keyboard.insertText('b');
  await settle();
  expect(await alerts()).toEqual(['first failure']);

  // Theme change while the announcement is pending: still exactly one.
  message = 'second failure';
  await page.keyboard.insertText('c');
  await expect(banner).toHaveText('second failure');
  await page.getByTestId('theme-select').selectOption({ index: 1 });
  await settle();
  expect(await alerts()).toEqual(['first failure', 'second failure']);

  // Typing on after the announcement, same message: nothing new.
  await editorOf(page).click();
  await page.keyboard.insertText('d');
  await settle();
  expect(await alerts()).toHaveLength(2);

  // A correction empties the region, the next error is announced again.
  state = 'ok';
  await page.keyboard.insertText('e');
  await expect(banner).toBeHidden();
  await expect(announcer).toHaveText('');
  state = 'error';
  await page.keyboard.insertText('f');
  await expect(announcer).toHaveText('second failure');
  expect(await alerts()).toHaveLength(3);

  // PNG download errors are announced, also when repeated.
  message = 'png failure';
  await page.locator('#download-png').click();
  await expect(announcer).toHaveText('png failure');
  await page.locator('#download-png').click();
  await expect.poll(alerts).toHaveLength(5);

  // An aborted render request.
  state = 'abort';
  await editorOf(page).click();
  await page.keyboard.insertText('g');
  await expect(announcer).toHaveText(/^Network error: /);
});

test('buttons and keys zoom the preview', async ({ page }) => {
  await page.goto('/');
  const zoomButtons = ['zoom-out', 'zoom-in', 'zoom-fit'].map((id) => page.getByTestId(id));
  const status = page.getByTestId('status-announcer');
  for (const button of zoomButtons) {
    await expect(button).toHaveAttribute('aria-disabled', 'true');
    await expect(button).toHaveCSS('color', 'rgb(100, 116, 139)');
    await button.click({ force: true });
  }
  await previewOf(page).press('+');
  await expect(status).toHaveText('');

  await renderScript(page);
  const level = page.getByTestId('zoom-level');
  await expect(level).toHaveText('Fit (100%)');
  const fit = await svgWidth(page);

  await page.getByTestId('zoom-in').click();
  expect(await svgWidth(page)).toBeCloseTo(fit * 1.25, 0);
  await expect(status).toHaveText('Zoom 125%');
  await page.getByTestId('zoom-out').click();
  expect(await svgWidth(page)).toBeCloseTo(fit, 0);

  await previewOf(page).press('+');
  await previewOf(page).press('=');
  expect(await svgWidth(page)).toBeCloseTo(fit * 1.5, 0);
  await previewOf(page).press('-');
  expect(await svgWidth(page)).toBeCloseTo(fit * 1.25, 0);
  await previewOf(page).press('0');
  await expect(level).toHaveText('Fit (100%)');
  expect(await svgWidth(page)).toBeCloseTo(fit, 0);

  await zoomToMaximum(page);
  const max = await svgWidth(page);
  expect(max).toBeCloseTo(fit * 8, 0);
  await expect(page.getByTestId('zoom-in')).toHaveCSS('color', 'rgb(100, 116, 139)');
  const said = await status.textContent();
  await page.getByTestId('zoom-in').click({ force: true });
  await previewOf(page).press('+');
  expect(await svgWidth(page)).toBeCloseTo(max, 0);
  expect(await status.textContent()).toBe(said);

  // The left edge of a wide diagram is reachable.
  const leftGap = await previewOf(page).evaluate((preview) => {
    preview.scrollLeft = 0;
    const svg = preview.querySelector(':scope > svg');
    return svg.getBoundingClientRect().left - preview.getBoundingClientRect().left - preview.clientLeft;
  });
  expect(leftGap).toBeGreaterThanOrEqual(0);

  // Zoom survives a re-render.
  await renderScript(page, `${DIAGRAM}\n// changed`);
  expect(await svgWidth(page)).toBeCloseTo(max, 0);

  // Keys typed into the editor do not zoom.
  await editorOf(page).press('+');
  expect(await svgWidth(page)).toBeCloseTo(max, 0);
});

test('Ctrl + wheel zooms around the pointer', async ({ page }) => {
  await page.goto('/');
  await renderScript(page);
  const wheel = (ctrlKey) =>
    previewOf(page).evaluate((preview, withCtrl) => {
      const rect = preview.getBoundingClientRect();
      let prevented = 0;
      for (let i = 0; i < 10; i++) {
        const event = new WheelEvent('wheel', {
          deltaY: -2,
          ctrlKey: withCtrl,
          clientX: rect.left + rect.width / 2,
          clientY: rect.top + 60,
          bubbles: true,
          cancelable: true,
        });
        preview.dispatchEvent(event);
        if (event.defaultPrevented) prevented++;
      }
      return prevented;
    }, ctrlKey);
  const before = await svgWidth(page);

  expect(await wheel(false)).toBe(0);
  expect(await svgWidth(page)).toBeCloseTo(before, 0);

  expect(await wheel(true)).toBe(10);
  expect((await svgWidth(page)) / before).toBeCloseTo(Math.exp(0.2), 2);
  await expect(page.getByTestId('status-announcer')).toHaveText('Zoom 122%');
});

test('dragging pans an oversized diagram and the scrollbars are large enough', async ({ page }, testInfo) => {
  await page.goto('/');
  await renderScript(page);
  await zoomToMaximum(page);
  const preview = previewOf(page);
  await expect(preview).toHaveClass(/pannable/);

  // 8 px are the two 4 px borders; the rest is the vertical scrollbar.
  expect(await preview.evaluate((el) => el.offsetWidth - el.clientWidth - 8)).toBeGreaterThanOrEqual(24);

  const start = await preview.evaluate((el) => {
    el.scrollLeft = 200;
    el.scrollTop = 200;
    const rect = el.getBoundingClientRect();
    for (let y = rect.top + 150; y < rect.bottom - 40; y += 20) {
      for (let x = rect.left + 150; x < rect.right - 40; x += 20) {
        const hit = document.elementFromPoint(x, y);
        if (el.contains(hit) && !hit.closest('.kuml-draggable, a')) return { x, y };
      }
    }
    return null;
  });
  expect(start).not.toBeNull();
  const scroll = () => preview.evaluate((el) => ({ left: el.scrollLeft, top: el.scrollTop }));
  const before = await scroll();
  await page.mouse.move(start.x, start.y);
  await page.mouse.down();
  await page.mouse.move(start.x - 100, start.y - 80, { steps: 5 });
  await expect(preview).toHaveClass(/panning/);
  await page.mouse.up();
  const after = await scroll();
  expect(after.left - before.left).toBeCloseTo(100, 0);
  expect(after.top - before.top).toBeCloseTo(80, 0);
  expect(await page.evaluate(() => window.getSelection().toString())).toBe('');
  await expect(preview).not.toHaveClass(/panning/);
  await page.screenshot({ path: testInfo.outputPath('scrollbars.png') });

  // Clicking the track is the alternative without a drag gesture.
  const track = await preview.evaluate((el) => {
    el.scrollLeft = 0;
    const rect = el.getBoundingClientRect();
    return { x: rect.left + 4 + el.clientWidth - 40, y: rect.top + 4 + el.clientHeight + 12 };
  });
  await page.mouse.click(track.x, track.y);
  await expect.poll(async () => (await scroll()).left).toBeGreaterThan(0);
});

test('node drag-and-drop works at 200 % and keeps the zoom', async ({ page }) => {
  await page.setViewportSize({ width: 1600, height: 1000 });
  await page.goto('/');
  const { nodes, grid } = await renderScript(page);
  for (let i = 0; i < 3; i++) await page.getByTestId('zoom-in').click();
  await expect(page.getByTestId('zoom-level')).toHaveText('200%');

  const cellOf = (x, y) => ({
    col: Math.floor((x - grid.originX) / grid.cellW),
    row: Math.floor((y - grid.originY) / grid.cellH),
  });
  const occupied = new Set(nodes.map((n) => JSON.stringify(cellOf(n.x + n.w / 2, n.y + n.h / 2))));
  const cells = [];
  for (let row = 0; row < grid.rows; row++) for (let col = 0; col < grid.cols; col++) cells.push({ col, row });
  const target = cells.find((cell) => !occupied.has(JSON.stringify(cell)));
  expect(target, 'a free grid cell').toBeDefined();
  const node = nodes.find((n) => n.id === 'Alpha');

  const toClient = (point) =>
    svgOf(page).evaluate((svg, p) => {
      const client = new DOMPoint(p.x, p.y).matrixTransform(svg.getScreenCTM());
      return { x: client.x, y: client.y };
    }, point);
  const from = await toClient({ x: node.x + node.w / 2, y: node.y + node.h / 2 });
  const to = await toClient({
    x: grid.originX + (target.col + 0.5) * grid.cellW,
    y: grid.originY + (target.row + 0.5) * grid.cellH,
  });
  const box = await previewOf(page).boundingBox();
  expect(to.x).toBeLessThan(box.x + box.width);
  expect(to.y).toBeLessThan(box.y + box.height);

  const hint = page.waitForRequest('**/api/layout/hint');
  const hintResponse = page.waitForResponse('**/api/layout/hint');
  await page.mouse.move(from.x, from.y);
  await page.mouse.down();
  await page.mouse.move(to.x, to.y, { steps: 8 });
  await page.mouse.up();
  expect((await hint).postDataJSON()).toMatchObject({ elementId: 'Alpha', col: target.col, row: target.row });
  expect((await (await hintResponse).json()).ok).toBe(true);
  await expect(page.getByTestId('zoom-level')).toHaveText('200%');
});

const scrollOf = (page) => previewOf(page).evaluate((el) => ({ left: el.scrollLeft, top: el.scrollTop }));

test('choosing an example starts at fit with the view at the origin', async ({ page }) => {
  await page.goto('/');
  await renderScript(page);
  await zoomToMaximum(page);
  await previewOf(page).evaluate((el) => {
    el.scrollLeft = 200;
    el.scrollTop = 200;
  });
  expect(await scrollOf(page)).toEqual({ left: 200, top: 200 });
  const examples = page.getByTestId('examples-select');
  await expect(examples.locator('option')).not.toHaveCount(1);

  const rendered = page.waitForResponse((r) => r.url().endsWith('/api/render'));
  await examples.selectOption({ index: 1 });
  expect((await (await rendered).json()).ok).toBe(true);
  await expect(page.getByTestId('zoom-level')).toHaveText(/^Fit \(\d+%\)$/);
  expect(await scrollOf(page)).toEqual({ left: 0, top: 0 });
});

test('fit mode follows a change of the window size', async ({ page }) => {
  await page.setViewportSize({ width: 1600, height: 900 });
  await page.goto('/');
  await renderScript(page);
  const wide = await svgWidth(page);
  const level = page.getByTestId('zoom-level');
  const wideLevel = await level.textContent();
  const available = () => previewOf(page).evaluate((el) => el.clientWidth - 24);

  await page.setViewportSize({ width: 500, height: 900 });
  expect(await available()).toBeLessThan(wide);
  await expect.poll(async () => Math.abs((await svgWidth(page)) - (await available()))).toBeLessThan(1);
  await expect(level).not.toHaveText(wideLevel);

  await page.setViewportSize({ width: 1600, height: 900 });
  await expect.poll(() => svgWidth(page)).toBeCloseTo(wide, 0);
  await expect(level).toHaveText(wideLevel);
});

test('after a failed render, dragging over a node pans', async ({ page }) => {
  await page.goto('/');
  await renderScript(page);
  await zoomToMaximum(page);
  const preview = previewOf(page);
  const node = preview.locator('.kuml-draggable').first();
  await node.evaluate((el) => el.setAttribute('data-test-node', ''));

  await setScript(page, 'this is not kUML');
  await expect(page.getByTestId('error-panel')).toBeVisible();
  await expect(preview.locator('.kuml-draggable')).toHaveCount(0);

  const start = await preview.locator('[data-test-node]').evaluate((el) => {
    el.scrollIntoView({ block: 'center', inline: 'center' });
    const rect = el.getBoundingClientRect();
    const x = rect.left + rect.width / 2;
    const y = rect.top + rect.height / 2;
    return { x, y, onNode: el.contains(document.elementFromPoint(x, y)) };
  });
  expect(start.onNode).toBe(true);
  const before = await scrollOf(page);
  // Drag towards the side that still has room to scroll.
  const dx = before.left >= 60 ? 60 : -60;
  await page.mouse.move(start.x, start.y);
  await page.mouse.down();
  await page.mouse.move(start.x + dx, start.y, { steps: 5 });
  await page.mouse.up();
  expect((await scrollOf(page)).left - before.left).toBeCloseTo(-dx, 0);
});

test('a narrow window keeps the placeholder and the zoom buttons inside the preview', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 700 });
  await page.goto('/');
  const preview = previewOf(page);
  await expect(preview.locator(':scope > em')).toBeVisible();
  expect(await preview.evaluate((el) => el.scrollWidth - el.clientWidth)).toBeLessThanOrEqual(0);

  await renderScript(page);
  const container = await page.locator('#preview-container').boundingBox();
  const right = Math.min(container.x + container.width, 375);
  for (const id of ['zoom-out', 'zoom-in', 'zoom-fit']) {
    const box = await page.getByTestId(id).boundingBox();
    expect(box.x, id).toBeGreaterThanOrEqual(container.x);
    expect(box.x + box.width, id).toBeLessThanOrEqual(right);
  }
});
