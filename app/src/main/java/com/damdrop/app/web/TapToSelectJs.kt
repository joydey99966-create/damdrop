package com.damdrop.app.web

/**
 * Injected after every page load. Enables tap-to-select: any element the user taps is
 * highlighted, its text + generated CSS selector + XPath + struck-through info is collected,
 * and posted as JSON to the Android `Android.postMessage` bridge.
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
    '.damdrop-highlight{outline:3px solid #009688 !important;outline-offset:1px !important;background-color:rgba(0,150,136,0.12) !important;}' +
    '.damdrop-highlight-bad{outline:3px solid #B3261E !important;outline-offset:1px !important;background-color:rgba(179,38,30,0.12) !important;}';
  (document.head || document.documentElement).appendChild(style);

  function cssEscape(s) {
    if (window.CSS && CSS.escape) { return CSS.escape(s); }
    return String(s).replace(/[^a-zA-Z0-9_-]/g, '\\\\${'$'}&');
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
    // 1) tapped element itself is a struck tag
    var tag = el.tagName.toLowerCase();
    if (tag === 'del' || tag === 's' || tag === 'strike') { return true; }
    // 2) tapped element is INSIDE a struck element
    if (el.closest) {
      var anc = el.closest('del, s, strike');
      if (anc) { return true; }
    }
    // 3) tapped element (or a descendant) has strike class/style
    if (hasStrikeClass(el) || hasStrikeStyle(el)) { return true; }
    // 4) tapped element CONTAINS a struck element (self-subtree only)
    if (el.querySelector && el.querySelector('del, s, strike')) { return true; }
    var kids = el.querySelectorAll ? el.querySelectorAll('*') : [];
    for (var i = 0; i < kids.length && i < 300; i++) {
      if (hasStrikeClass(kids[i]) || hasStrikeStyle(kids[i])) { return true; }
    }
    return false;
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
    // ignore our own injected style node
    if (el.id === '__damdrop_style') { return; }
    ev.preventDefault();
    ev.stopPropagation();
    if (ev.stopImmediatePropagation) { ev.stopImmediatePropagation(); }

    clearHighlight();
    var struck = isStruck(el);
    el.classList.add(struck ? 'damdrop-highlight-bad' : 'damdrop-highlight');

    var text = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
    var data = {
      text: text,
      selector: cssPath(el),
      xpath: xpathOf(el),
      struckThrough: struck,
      name: document.title || '',
      image: pickImage() || '',
      shop: location.hostname || '',
      url: location.href || ''
    };
    try {
      if (window.Android && Android.postMessage) { Android.postMessage(JSON.stringify(data)); }
    } catch (e) {}
  }

  document.addEventListener('click', onClick, true);
})();
"""

