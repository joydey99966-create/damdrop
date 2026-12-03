package com.damdrop.app.web

/**
 * Background-check reader injected into a headless WebView. Reads the
 * current price from the stored selector / XPath, with documented
 * fallbacks. Returns JSON via the `evaluateJavascript` callback:
 * `{found, priceText, isStruckThrough, outOfStock, matchedBy, hasNumber}`.
 *
 * Fallback order (never guess): (a) stored CSS selector, (b) stored XPath,
 * (c) the previously saved element text, (d) a price-like element near the
 * product title. A struck-through element is never returned as the price.
 * Out-of-stock phrases are checked in English and Bangla — a bare "শেষ"
 * is deliberately NOT used: it means "end/finished" and false-positives on
 * ordinary pages ("শেষ তারিখ", …). Pure read; nothing is injected onto
 * the page beyond the function definition.
 *
 * No Kotlin interpolation; no `$`; no backticks inside the JS.
 */
const val READ_PRICE_FN_JS: String = """
(function() {
  var STRIKE_CLASS = /(strike|crossed|strikethrough|strike-through|line-through|old-price|price-old|original-price|compare-at|was-price|list-price|mrp)/i;
  var DIGIT = '[0-9০-৯]';
  var NUM_RE = new RegExp(DIGIT + '[0-9০-৯\\s.,]*' + DIGIT + '|' + DIGIT);

  function hasStrikeStyle(node) {
    try { var cs = window.getComputedStyle(node); var td = (cs.textDecorationLine || cs.textDecoration || ''); if (td.indexOf('line-through') !== -1) { return true; } } catch (e) {}
    return false;
  }
  function hasStrikeClass(node) { var cls = (node.getAttribute('class') || '') + ' ' + (node.getAttribute('style') || ''); return STRIKE_CLASS.test(cls); }
  function isStruck(el) {
    if (!(el instanceof Element)) { return false; }
    var tag = el.tagName.toLowerCase();
    if (tag === 'del' || tag === 's' || tag === 'strike') { return true; }
    if (el.closest) { var anc = el.closest('del, s, strike'); if (anc) { return true; } }
    if (hasStrikeClass(el) || hasStrikeStyle(el)) { return true; }
    if (el.querySelector && el.querySelector('del, s, strike')) { return true; }
    var kids = el.querySelectorAll ? el.querySelectorAll('*') : [];
    for (var i = 0; i < kids.length && i < 300; i++) { if (hasStrikeClass(kids[i]) || hasStrikeStyle(kids[i])) { return true; } }
    return false;
  }

  function readEl(el) { return ((el.innerText || el.textContent || '') + '').replace(/\s+/g, ' ').trim(); }
  function norm(s) { return (s + '').replace(/\s+/g, ' ').trim().toLowerCase(); }

  function findByXpath(xp) {
    try { var r = document.evaluate(xp, document, null, XPathResult.FIRST_ORDERED_NODE_TYPE, null); return r.singleNodeValue; } catch (e) { return null; }
  }

  function findBySavedText(saved) {
    var target = norm(saved);
    if (!target) { return null; }
    var all = document.querySelectorAll('body *');
    var best = null;
    for (var i = 0; i < all.length && i < 5000; i++) {
      var el = all[i];
      var t = norm(readEl(el));
      if (t === target) { if (NUM_RE.test(t)) { return el; } if (!best) { best = el; } }
    }
    if (best) { return best; }
    for (var j = 0; j < all.length && j < 5000; j++) {
      var t2 = norm(readEl(all[j]));
      if (t2.indexOf(target) !== -1 && NUM_RE.test(t2)) { return all[j]; }
    }
    return null;
  }

  function findPriceNearTitle() {
    var head = document.querySelector('h1, h2, [class*="title" i], [class*="name" i], [id*="title" i]');
    var scope = head ? (head.parentElement || document.body) : document.body;
    var cands = scope.querySelectorAll ? scope.querySelectorAll('*') : [];
    var titleRect = null; try { titleRect = head ? head.getBoundingClientRect() : null; } catch (e) {}
    var best = null; var bestScore = -1e9;
    for (var i = 0; i < cands.length && i < 4000; i++) {
      var el = cands[i];
      if (el.children && el.children.length > 3) { continue; }
      var t = readEl(el);
      if (!t || t.length > 60) { continue; }
      if (!NUM_RE.test(t)) { continue; }
      if (isStruck(el)) { continue; }
      var score = 0;
      if (/(price|cost|amount|৳|rs|tk|bdt|usd|inr|\\$|€|£|₹)/i.test(t + ' ' + (el.getAttribute('class') || '') + ' ' + (el.getAttribute('id') || ''))) { score += 5; }
      if (titleRect) { try { var r = el.getBoundingClientRect(); var dy = Math.abs(r.top - titleRect.bottom); score += Math.max(0, 1000 - dy); } catch (e2) {} }
      if (score > bestScore) { bestScore = score; best = el; }
    }
    if (best) { return best; }
    var any = document.querySelectorAll('body *');
    for (var k = 0; k < any.length && k < 5000; k++) {
      var tk = readEl(any[k]);
      if (tk && tk.length <= 60 && NUM_RE.test(tk) && !isStruck(any[k])) { return any[k]; }
    }
    return null;
  }

  function pageOutOfStock() {
    var t = norm((document.body && document.body.innerText) || '');
    var phrases = ['out of stock', 'out-of-stock', 'sold out', 'currently unavailable', 'স্টক নেই', 'স্টকে নেই', 'স্টক আউট', 'স্টক শেষ', 'মজুদ নেই', 'শেষ হয়ে গেছে'];
    for (var i = 0; i < phrases.length; i++) { if (t.indexOf(norm(phrases[i])) !== -1) { return true; } }
    return false;
  }

  window.__damdropRead = function(opts) {
    opts = opts || {};
    var el = null; var matchedBy = 'none';
    if (opts.selector) { try { el = document.querySelector(opts.selector); } catch (e) { el = null; } if (el) { matchedBy = 'selector'; } }
    if (!el && opts.xpath) { el = findByXpath(opts.xpath); if (el) { matchedBy = 'xpath'; } }
    if (!el && opts.savedText) { el = findBySavedText(opts.savedText); if (el) { matchedBy = 'savedText'; } }
    if (!el) { el = findPriceNearTitle(); if (el) { matchedBy = 'nearTitle'; } }
    var text = el ? readEl(el) : '';
    return {
      found: !!el,
      priceText: text,
      isStruckThrough: el ? isStruck(el) : false,
      outOfStock: pageOutOfStock(),
      matchedBy: matchedBy,
      hasNumber: new RegExp(DIGIT).test(text)
    };
  };
})();
"""

/** The evaluateJavascript call expression. `argsJson` must be a JSON object string. */
fun readPriceCall(argsJson: String): String = "window.__damdropRead($argsJson)"
