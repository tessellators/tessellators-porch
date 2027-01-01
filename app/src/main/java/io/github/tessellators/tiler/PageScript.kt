package io.github.tessellators.tiler

/**
 * Runs in every page, before the page's own code. It does two things:
 *  - tells the app whether a touch starts at the top of whatever is scrolled there, because Home Assistant,
 *    Grafana and others scroll an inner box that the WebView itself knows nothing about;
 *  - notices sign-in forms, including ones inside web components, to fill and remember them.
 */
const val PAGE_SCRIPT = """
(() => {
  const app = window.tilerApp;
  if (!app) return;
  const post = o => app.postMessage(JSON.stringify(o));

  addEventListener('touchstart', e => {
    let top = e.touches.length === 1 && (document.scrollingElement?.scrollTop ?? 0) <= 0
      && (window.visualViewport?.offsetTop ?? 0) < 1;
    for (const n of e.composedPath()) {
      if (!top) break;
      if (!(n instanceof Element)) continue;
      const s = getComputedStyle(n);
      if (n.scrollTop > 0 && /auto|scroll|overlay/.test(s.overflowY)) top = false;
      if (/none|pan-x|pan-down/.test(s.touchAction)) top = false;
      if (n.tagName === 'CANVAS' || n.type === 'range') top = false;
    }
    post({ t: 'touch', top });
  }, { capture: true, passive: true });

  if (window.top !== window) return;

  const inputs = (root, out = []) => {
    for (const e of root.querySelectorAll('*')) {
      if (e.tagName === 'INPUT') out.push(e);
      if (e.shadowRoot) inputs(e.shadowRoot, out);
    }
    return out;
  };
  const shown = e => e.isConnected && e.getClientRects().length > 0;
  const form = () => {
    const all = inputs(document).filter(shown);
    const secrets = all.filter(e => e.type === 'password');
    if (secrets.length !== 1) return null;
    const names = all.slice(0, all.indexOf(secrets[0])).filter(e => /^(text|email|tel|)$/.test(e.type));
    return { user: names.pop() ?? null, pass: secrets[0] };
  };
  const put = (e, v) => {
    if (!e || e.value || !v) return;
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(e, v);
    e.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
    e.dispatchEvent(new Event('change', { bubbles: true, composed: true }));
  };

  app.onmessage = e => {
    const d = JSON.parse(e.data), f = form();
    if (f) { put(f.user, d.user); put(f.pass, d.pass); }
  };

  const seen = new WeakSet();
  let until = 0, where = '', settled = false, readyAt = 0;
  setInterval(() => {
    const now = Date.now();
    if (location.href !== where) { where = location.href; until = now + 20000; }
    if (document.readyState !== 'loading' && !readyAt) readyAt = now;
    if (now > until || document.hidden) return;
    const f = form();
    if (f && !seen.has(f.pass)) { seen.add(f.pass); settled = true; post({ t: 'form' }); }
    if (!f && !settled && readyAt && now - readyAt > 2500) { settled = true; post({ t: 'noform' }); }
  }, 500);

  let watching = 0;
  const tried = () => {
    const f = form();
    if (!f || !f.pass.value) return;
    post({ t: 'tried', user: f.user?.value ?? '', pass: f.pass.value });
    clearInterval(watching);
    const end = Date.now() + 15000;
    watching = setInterval(() => {
      if (Date.now() > end) clearInterval(watching);
      else if (!shown(f.pass) && !form()) { clearInterval(watching); post({ t: 'noform' }); }
    }, 700);
  };
  addEventListener('click', tried, true);
  addEventListener('submit', tried, true);
  addEventListener('keydown', e => { if (e.key === 'Enter') tried(); }, true);
})();
"""

/**
 * Makes a page lay itself out for a computer. The user agent alone isn't enough: pages such as Grafana choose
 * by width, and their viewport tag asks for the width of the phone.
 */
const val DESKTOP_SCRIPT = """
(() => {
  if (window.top !== window) return;
  const want = 'width=980';
  const fix = () => {
    const tags = document.head.querySelectorAll('meta[name="viewport" i]');
    for (const t of tags) if (t.content !== want) t.content = want;
    if (tags.length) return;
    const t = document.createElement('meta');
    t.name = 'viewport';
    t.content = want;
    document.head.append(t);
  };
  const wait = new MutationObserver(() => {
    if (!document.head) return;
    wait.disconnect();
    fix();
    new MutationObserver(fix).observe(document.head, { childList: true, subtree: true, attributes: true, attributeFilter: ['content'] });
  });
  wait.observe(document, { childList: true, subtree: true });
})();
"""

/** The user agent of Chrome on a computer, with the version of the phone's own. */
fun desktopAgent(phoneAgent: String): String {
    val version = Regex("Chrome/([\\d.]+)").find(phoneAgent)?.groupValues?.get(1) ?: "145.0.0.0"
    return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$version Safari/537.36"
}
