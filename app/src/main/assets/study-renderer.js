/* Trusted offline bootstrap. Imported HTML is sanitized before reaching this document. */
(function () {
  'use strict';
  var errors = 0;
  document.querySelectorAll('.math-source').forEach(function (node) {
    var tex = node.getAttribute('data-tex') || '';
    try {
      katex.render(tex, node, {
        displayMode: node.getAttribute('data-display') === 'true',
        throwOnError: true, trust: false, maxExpand: 1000, maxSize: 20,
        output: 'htmlAndMathml', strict: 'ignore', macros: {}
      });
    } catch (_) {
      errors++;
      node.classList.add('math-error');
      node.textContent = tex;
      node.setAttribute('aria-label', 'Formula source: ' + tex);
      node.setAttribute('title', 'Formula could not be rendered; original source is shown.');
    }
  });
  document.body.setAttribute('data-formula-errors', String(errors));
  document.body.setAttribute('data-render-ready', 'true');
  var lastHeight = -1;
  function report() {
    // The body rectangle omits collapsed margins and some overflowing math layout. Measure
    // the complete scrollable document so short formulas do not become clipped inner scrollers.
    var height = Math.ceil(Math.max(document.body.getBoundingClientRect().bottom,
      document.body.scrollHeight, document.documentElement.scrollHeight));
    if (height === lastHeight) return;
    lastHeight = height;
    if (window.RevispringBridge) {
      window.RevispringBridge.contentReady(document.body.getAttribute('data-document-token'), height, errors);
    }
  }
  window.addEventListener('load', report);
  window.addEventListener('resize', report);
  if (document.fonts && document.fonts.ready) document.fonts.ready.then(report);
  if (window.ResizeObserver) new ResizeObserver(report).observe(document.body);
  document.querySelectorAll('img').forEach(function (image) {
    image.addEventListener('load', report);
    image.addEventListener('error', function () {
      var fallback = document.createElement('span');
      fallback.className = 'missing-media';
      fallback.textContent = '[' + (image.alt || 'Image') + ' — image unavailable]';
      image.replaceWith(fallback);
      report();
    });
  });
  report();
})();
