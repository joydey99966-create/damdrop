package com.damdrop.app.web

/**
 * Injected after every page load in the add-product WebView. Enables
 * manual tap-to-select: the price-like text nearest the tapped element is
 * highlighted with a teal outline, and the selection is reported to the
 * Android bridge.
 *
 * The bridge call is `window.Android.onPriceTapped(priceText, selector,
 * xpath, elementText, isStruckThrough)`. For compatibility with the
 * existing add-product bridge, the same selection is ALSO posted as JSON
 * via `window.Android.postMessage(json)` when that method exists (it
 * carries the page name, image, shop and URL the confirm bar needs).
 * Both calls are guarded: a bridge that implements only one of them still
 * works, and a missing bridge never breaks the page.
 *
 * A struck-through element gets a red outline instead of teal, so the user
 * can see at a glance that they tapped the crossed-out original price and
 * should tap the real selling price instead.
 *
 * No Kotlin string interpolation is used inside; no `$` in JS; no backticks.
 */
const val TAP_TO_SELECT_JS: String = """
(function() {
  if (window.__damdropInstalled) { return; }
  window.__damdropInstalled = true;

  var style = document.createElement('style');
  style.id = '__damdrop_style';
  style.textContent =
    '.damdrop-highlight{outline:3px solid #06A59D !important;outline-offset:1px !important;background-color:rgba(6,165,157,0.12) !important;}' +
    '.damdrop-highlight-bad{outline:3px solid #B3261E !important;outline-offset:1px !important;background-color:rgba(179,38,30,0.12) !important;}';
  (document.head || document.documentElement).appendChild(style);

  function cssEscape(s) {
    if (window.CSS && CSS.escape) { return CSS.escape(s); }
    return String(s).replace(/[^a-zA-Z0-9_-]/g, '\\\$&');
  }

  function cssPath(el) {
    if (!(el instanceof Element)) { return ''; }
    if (el.id) { return '#' + cssEscape(el.id); }
    var parts = [];
    var node = el;
    while (node && node.nodeType === 1 && node !== document.documentElement) {
      var part = node.tagName.toLowerCase();
      if (node.id) { part = part + '#' + cssEscape(node.id); parts.unshift(part); break; }
      var cls = (node.getAttribute('class') || '').trim().split(/\s+/).filter(Boolean);
      if (cls.length) { part = part + '.' + cls.map(cssEscape).join('.'); }
      var parent = node.parentElement;
      if (parent) {
        var sameTag = Array.prototype.filter.call(parent.children, function(c){ return c.tagName === node.tagName; });
        if (sameTag.length > 1) {
          var idx = Array.prototype.indexOf.call(sameTag, node) + 1;
          part = part + ':nth-of-type(' + idx + ')';
        }
      }
      parts.unshift(part);
      node = parent;
    }
    return parts.join(' > ');
  }

  function xpathOf(el) {
    if (!(el instanceof Element)) { return ''; }
    var segs = [];
    var node = el;
    while (node && node.nodeType === 1) {
      var name = node.tagName.toLowerCase();
      var parent = node.parentElement;
      if (parent) {
        var sameTag = Array.prototype.filter.call(parent.children, function(c){ return c.tagName === node.tagName; });
        if (sameTag.length > 1) {
          name = name + '[' + (Array.prototype.indexOf.call(sameTag, node) + 1) + ']';
        }
      }
      segs.unshift(name);
      node = parent;
      if (node === document.documentElement) { segs.unshift('html'); break; }
    }
    return '/' + segs.join('/');
  }

  function isStruck(el) {
    if (!(el instanceof Element)) { return false; }
    var STRIKE_CLASS = /(strike|crossed|strikethrough|strike-through|line-through|old-price|price-old|original-price|compare-at|was-price|list-price|mrp)/i;
    function hasStrikeStyle(node) {
      try {
        var cs = window.getComputedStyle(node);
        var td = (cs.textDecorationLine || cs.textDecoration || '');
        if (td.indexOf('line-through') !== -1) { return true; }
      } catch (e) {}
      return false;
    }
    function hasStrikeClass(node) {
      var cls = (node.getAttribute('class') || '') + ' ' + (node.getAttribute('style') || '');
      return STRIKE_CLASS.test(cls);
    }
    var tag = el.tagName.toLowerCase();
    if (tag === 'del' || tag === 's' || tag === 'strike') { return true; }
    if (el.closest) {
      var anc = el.closest('del, s, strike');
      if (anc) { return true; }
    }
    if (hasStrikeClass(el) || hasStrikeStyle(el)) { return true; }
    if (el.querySelector && el.querySelector('del, s, strike')) { return true; }
    var kids = el.querySelectorAll ? el.querySelectorAll('*') : [];
    for (var i = 0; i < kids.length && i < 300; i++) {
      if (hasStrikeClass(kids[i]) || hasStrikeStyle(kids[i])) { return true; }
    }
    return false;
  }

  function ownText(el) {
    return (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
  }
  function looksLikePrice(t) {
    if (!t || t.length > 60) return false;
    if (!/[0-9০-৯]/.test(t)) return false;
    return true;
  }
  function pickImage() {
    var og = document.querySelector('meta[property="og:image"], meta[name="og:image"], meta[name="twitter:image"]');
    if (og && og.getAttribute('content')) { return og.getAttribute('content'); }
    var imgs = document.images || [];
    var best = null; var bestArea = 0;
    for (var i = 0; i < imgs.length && i < 300; i++) {
      var im = imgs[i];
      var area = (im.naturalWidth || im.width || 0) * (im.naturalHeight || im.height || 0);
      var src = im.currentSrc || im.src || '';
      if (src && area > bestArea) { bestArea = area; best = src; }
    }
    return best;
  }

  function clearHighlight() {
    var prev = document.querySelectorAll('.damdrop-highlight, .damdrop-highlight-bad');
    for (var i = 0; i < prev.length; i++) { prev[i].classList.remove('damdrop-highlight'); prev[i].classList.remove('damdrop-highlight-bad'); }
  }

  function onClick(ev) {
    var el = ev.target;
    if (!el || el.nodeType !== 1) { return; }
    if (el.id === '__damdrop_style') { return; }
    ev.preventDefault();
    ev.stopPropagation();
    if (ev.stopImmediatePropagation) { ev.stopImmediatePropagation(); }

    // Walk up from the tap target to the nearest price-like text (max 4 levels).
    var target = el;
    var hops = 0;
    while (target && hops < 4 && !looksLikePrice(ownText(target))) {
      target = target.parentElement;
      hops++;
    }
    if (!target || !looksLikePrice(ownText(target))) { target = el; }

    clearHighlight();
    var struck = isStruck(target);
    target.classList.add(struck ? 'damdrop-highlight-bad' : 'damdrop-highlight');

    var text = ownText(target);
    var selector = cssPath(target);
    var xpath = xpathOf(target);
    var data = {
      priceText: text,
      text: text,
      selector: selector,
      xpath: xpath,
      elementText: text,
      isStruckThrough: struck,
      struckThrough: struck,
      name: document.title || '',
      image: pickImage() || '',
      shop: location.hostname || '',
      url: location.href || ''
    };
    try {
      if (window.Android && typeof window.Android.onPriceTapped === 'function') {
        window.Android.onPriceTapped(text, selector, xpath, text, struck);
      }
    } catch (e) {}
    try {
      if (window.Android && typeof window.Android.postMessage === 'function') {
        window.Android.postMessage(JSON.stringify(data));
      }
    } catch (e2) {}
  }

  document.addEventListener('click', onClick, true);
})();
"""
