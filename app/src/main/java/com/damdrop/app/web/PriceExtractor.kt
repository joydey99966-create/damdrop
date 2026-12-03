package com.damdrop.app.web

import org.json.JSONObject

/**
 * ONE shared price extractor, used by BOTH the add-product WebView and the
 * background re-check worker — same code, same rules, no duplicates.
 *
 * [extractorJs] is injected into a WebView via `evaluateJavascript` after
 * page load + a 1-second settle delay. It runs three layers in order and
 * reports through `window.Android.onDetectionResult(json)`:
 *
 * Layer 1 — JSON-LD `Product → offers.price` (array → first entry with a
 * price). Accepted currencies: BDT / ৳ / Tk / USD / $ (missing currency
 * is accepted with an empty currency; any other stated currency is
 * skipped, not guessed).
 * Layer 2 — meta `og:price:amount` / `product:price:amount` (+ currency).
 * Layer 3 — heuristic DOM scan of visible text nodes, scored:
 * +3 currency mark, +3 near the product h1 or an Add-to-Cart / Buy-Now
 * button, +2 among the largest font sizes, +1 near the words
 * price / দাম / Add to Cart / Buy Now. EXCLUDED, never picked: inside
 * `<s>` / `<del>` / line-through, header / footer / related-products /
 * carousel sections, near "per month" / "মাসে" / "কিস্তি" / "EMI" /
 * "starting from" / "থেকে", and price ranges (two prices with – / to
 * between). Identical values are deduped; a tie between different values
 * prefers the one nearer the Buy button, otherwise there is no answer.
 *
 * Confidence: HIGH for layers 1–2, MEDIUM for a layer-3 clear winner,
 * LOW for a tie / weak signals. Callers treat LOW as "not detected" and
 * fall back (stored selector, or manual tap). A struck-through original
 * price near the product is captured whenever present (for the
 * fake-discount check) and reported as `originalPrice`.
 *
 * Never returns 0 and never invents a price: no answer is reported as
 * `"price": null` in the JSON, and [parse] returns null for it.
 */
object PriceExtractor {

    enum class Confidence { HIGH, MEDIUM, LOW }

    data class DetectionResult(
        val price: Double,
        val currency: String,
        val confidence: Confidence,
        val layer: Int,
        val originalPrice: Double?,
        val originalCurrency: String?,
    )

    /**
     * Parse the JSON posted to `onDetectionResult`. Null when there is no
     * usable price (no answer, or a price ≤ 0). The `outOfStock` flag in
     * the JSON is deliberately NOT part of [DetectionResult] — callers
     * that need it read it from the raw JSON themselves.
     */
    fun parse(json: String?): DetectionResult? {
        if (json.isNullOrBlank() || json == "null") return null
        return runCatching {
            val o = JSONObject(json)
            if (o.isNull("price")) return null
            val price = o.optDouble("price", Double.NaN)
            if (price.isNaN() || price <= 0.0) return null
            val confidence = when (o.optString("confidence", "LOW").uppercase()) {
                "HIGH" -> Confidence.HIGH
                "MEDIUM" -> Confidence.MEDIUM
                else -> Confidence.LOW
            }
            DetectionResult(
                price = price,
                currency = o.optString("currency", ""),
                confidence = confidence,
                layer = o.optInt("layer", 0),
                originalPrice = if (o.isNull("originalPrice")) null else {
                    o.optDouble("originalPrice", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
                },
                originalCurrency = o.optString("originalCurrency", "").ifEmpty { null },
            )
        }.getOrNull()
    }

    /** The detector JavaScript. No Kotlin interpolation is used inside it. */
    fun extractorJs(): String = EXTRACTOR_JS
}

/**
 * Runs immediately when evaluated. Reports exactly once via
 * `window.Android.onDetectionResult(JSON.stringify(result))` when the
 * bridge exists; silently does nothing when it does not.
 *
 * No `$`, no backticks, no Kotlin interpolation inside this script.
 */
private const val EXTRACTOR_JS: String = """
(function() {
  function bnToAscii(s) {
    var out = ''; var bn = '০১২৩৪৫৬৭৮৯';
    for (var i = 0; i < s.length; i++) {
      var idx = bn.indexOf(s.charAt(i));
      out += idx >= 0 ? String(idx) : s.charAt(i);
    }
    return out;
  }
  function cleanNum(s) {
    s = bnToAscii(String(s)).replace(/,/g, '').replace(/\s+/g, '');
    var m = s.match(/[0-9]+(\.[0-9]+)?/);
    if (!m) return null;
    var v = parseFloat(m[0]);
    return isNaN(v) ? null : v;
  }
  var DOLLAR = String.fromCharCode(36);
  function canonCurrency(t) {
    if (!t) return '';
    if (t.indexOf('৳') !== -1) return '৳';
    var u = t.toUpperCase();
    if (u.indexOf('BDT') !== -1 || u.indexOf('TK') !== -1) return '৳';
    if (t.indexOf(DOLLAR) !== -1 || u.indexOf('USD') !== -1) return DOLLAR;
    return '';
  }
  function hasCurrencyMark(t) {
    return t.indexOf('৳') !== -1 || /Tk|BDT|\\$/i.test(t);
  }
  function parsePriceText(t) {
    if (!t) return null;
    var v = cleanNum(t);
    if (v === null || v <= 0) return null;
    return { price: v, currency: canonCurrency(t) };
  }
  function readText(el) {
    return ((el.innerText || el.textContent || '') + '').replace(/\s+/g, ' ').trim();
  }
  function isStruckEl(el) {
    if (!(el instanceof Element)) return false;
    var tag = el.tagName.toLowerCase();
    if (tag === 'del' || tag === 's' || tag === 'strike') return true;
    if (el.closest) {
      var anc = el.closest('del, s, strike');
      if (anc) return true;
    }
    try {
      var cs = window.getComputedStyle(el);
      var td = (cs.textDecorationLine || cs.textDecoration || '');
      if (td.indexOf('line-through') !== -1) return true;
    } catch (e) {}
    return false;
  }
  function inExcludedArea(el) {
    if (!el || !el.closest) return false;
    return !!el.closest('header, footer, nav, [class*=related i], [class*=recommend i], [class*=carousel i], [class*=you-may i], [class*=also-like i], [class*=similar i]');
  }
  function pageOutOfStock() {
    var t = ((document.body && document.body.innerText) || '').toLowerCase();
    var phrases = ['out of stock', 'out-of-stock', 'sold out', 'currently unavailable', 'স্টক নেই', 'স্টকে নেই', 'স্টক শেষ', 'স্টক আউট', 'মজুদ নেই', 'শেষ হয়ে গেছে'];
    for (var i = 0; i < phrases.length; i++) {
      if (t.indexOf(phrases[i].toLowerCase()) !== -1) return true;
    }
    return false;
  }

  var result = { price: null, currency: '', confidence: 'LOW', layer: 0, originalPrice: null, originalCurrency: '', outOfStock: pageOutOfStock() };

  function finish() {
    try {
      if (window.Android && window.Android.onDetectionResult) {
        window.Android.onDetectionResult(JSON.stringify(result));
      }
    } catch (e) {}
  }

  // ---- struck-through original price (any layer; for the fake-discount check) ----
  function captureOriginal() {
    var best = null;
    var els = document.querySelectorAll('s, del, strike');
    for (var i = 0; i < els.length; i++) {
      var el = els[i];
      if (inExcludedArea(el)) continue;
      var pr = parsePriceText(readText(el));
      if (pr && (!best || pr.price > best.price)) best = pr;
    }
    if (!best) {
      var all = document.querySelectorAll('body *');
      for (var j = 0; j < all.length && j < 3000; j++) {
        var el2 = all[j];
        if (el2.children && el2.children.length > 0) continue;
        if (!isStruckEl(el2)) continue;
        if (inExcludedArea(el2)) continue;
        var pr2 = parsePriceText(readText(el2));
        if (pr2 && (!best || pr2.price > best.price)) best = pr2;
      }
    }
    if (best) {
      result.originalPrice = best.price;
      result.originalCurrency = best.currency;
    }
  }

  // ---- Layer 1: JSON-LD ----
  function findProduct(node) {
    if (!node) return null;
    if (node instanceof Array) {
      for (var i = 0; i < node.length; i++) {
        var f = findProduct(node[i]);
        if (f) return f;
      }
      return null;
    }
    if (typeof node === 'object') {
      var t = node['@type'];
      if (t === 'Product' || (t instanceof Array && t.indexOf('Product') !== -1)) return node;
      if (node['@graph']) {
        var g = findProduct(node['@graph']);
        if (g) return g;
      }
      for (var k in node) {
        if (node.hasOwnProperty(k)) {
          var r = findProduct(node[k]);
          if (r) return r;
        }
      }
    }
    return null;
  }
  function priceFromOffers(product) {
    var offers = product.offers;
    if (!offers) return null;
    var list = offers instanceof Array ? offers : [offers];
    for (var i = 0; i < list.length; i++) {
      var o = list[i];
      if (!o) continue;
      var raw = o.price;
      if (raw === undefined || raw === null) continue;
      var p = cleanNum(String(raw));
      if (p === null || p <= 0) continue;
      var curRaw = o.priceCurrency ? String(o.priceCurrency) : '';
      var cur = canonCurrency(curRaw);
      if (curRaw.trim() !== '' && cur === '') continue;
      return { price: p, currency: cur };
    }
    return null;
  }
  function layer1() {
    var scripts = document.querySelectorAll('script[type="application/ld+json"]');
    for (var i = 0; i < scripts.length; i++) {
      var data = null;
      try { data = JSON.parse(scripts[i].textContent || ''); } catch (e) { continue; }
      var product = findProduct(data);
      if (!product) continue;
      var found = priceFromOffers(product);
      if (found) return found;
    }
    return null;
  }

  // ---- Layer 2: meta tags ----
  function metaContent(prop) {
    var el = document.querySelector('meta[property="' + prop + '"], meta[name="' + prop + '"]');
    return el ? (el.getAttribute('content') || '') : '';
  }
  function layer2() {
    var amount = metaContent('og:price:amount') || metaContent('product:price:amount');
    if (!amount) return null;
    var p = cleanNum(amount);
    if (p === null || p <= 0) return null;
    var curRaw = metaContent('og:price:currency') || metaContent('product:price:currency');
    var cur = canonCurrency(curRaw);
    if (curRaw.trim() !== '' && cur === '') return null;
    return { price: p, currency: cur };
  }

  // ---- Layer 3: heuristic DOM scan ----
  function layer3() {
    var BAD_NEAR = /per month|মাসে|কিস্তি|EMI|starting from|থেকে/i;
    var PRICE_WORDS = /price|দাম|add to cart|buy now/i;
    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null);
    var cands = [];
    var node;
    var count = 0;
    while ((node = walker.nextNode()) && count < 5000) {
      count++;
      var t = (node.nodeValue || '').replace(/\s+/g, ' ').trim();
      if (!t || t.length > 80) continue;
      var pr = parsePriceText(t);
      if (!pr) continue;
      var el = node.parentElement;
      if (!el) continue;
      if (isStruckEl(el) || inExcludedArea(el)) continue;
      var ctx = t + ' ' + readText(el);
      if (BAD_NEAR.test(ctx)) continue;
      if (/[0-9০-৯][0-9০-৯\s,]*(\.[0-9০-৯]+)?\s*(–|-|—|to)\s*[0-9০-৯]/.test(t)) continue;
      var fs = 16;
      try { fs = parseFloat(window.getComputedStyle(el).fontSize) || 16; } catch (e) {}
      var parentText = '';
      try { parentText = el.parentElement ? readText(el.parentElement).slice(0, 300) : ''; } catch (e2) {}
      cands.push({ price: pr.price, currency: pr.currency, el: el, fontSize: fs, text: t, parentText: parentText });
    }
    if (cands.length === 0) return null;

    var maxFont = 0;
    for (var i = 0; i < cands.length; i++) maxFont = Math.max(maxFont, cands[i].fontSize);

    var h1 = document.querySelector('h1');
    var buyBtns = [];
    var btns = document.querySelectorAll('button, a');
    for (var b = 0; b < btns.length; b++) {
      var bt = (btns[b].innerText || '').toLowerCase();
      if (/add to cart|buy now|কিনুন|add to bag/i.test(bt)) buyBtns.push(btns[b]);
    }
    function rectDist(el, other) {
      try {
        var r = el.getBoundingClientRect();
        var o = other.getBoundingClientRect();
        return Math.abs(r.top - o.top) + Math.abs(r.left - o.left);
      } catch (e) { return 1e9; }
    }
    function distToBuy(el) {
      var best = 1e9;
      for (var i = 0; i < buyBtns.length; i++) best = Math.min(best, rectDist(el, buyBtns[i]));
      return best;
    }
    function distToH1(el) {
      if (!h1) return 1e9;
      return rectDist(el, h1);
    }

    // Dedup identical values, keeping the best-scored candidate per value.
    var byValue = {};
    for (var c = 0; c < cands.length; c++) {
      var cand = cands[c];
      cand.score = 0;
      if (hasCurrencyMark(cand.text)) cand.score += 3;
      cand.dBuy = distToBuy(cand.el);
      cand.dH1 = distToH1(cand.el);
      if (cand.dBuy < 800 || cand.dH1 < 800) cand.score += 3;
      if (cand.fontSize >= maxFont * 0.9) cand.score += 2;
      if (PRICE_WORDS.test(cand.parentText)) cand.score += 1;
      var key = String(cand.price);
      var prev = byValue[key];
      if (!prev || cand.score > prev.score || (cand.score === prev.score && cand.dBuy < prev.dBuy)) {
        byValue[key] = cand;
      }
    }
    var uniq = [];
    for (var k in byValue) uniq.push(byValue[k]);
    uniq.sort(function(a, b) { return b.score - a.score; });
    if (uniq.length === 0) return null;
    var top = uniq[0];
    if (uniq.length > 1 && uniq[1].score === top.score) {
      if (uniq[1].dBuy < top.dBuy) top = uniq[1];
      else if (uniq[1].dBuy === top.dBuy) return { tie: true };
    }
    var conf = top.score >= 3 ? 'MEDIUM' : 'LOW';
    return { price: top.price, currency: top.currency, confidence: conf };
  }

  try {
    captureOriginal();
    var l1 = layer1();
    if (l1) {
      result.price = l1.price; result.currency = l1.currency;
      result.confidence = 'HIGH'; result.layer = 1;
      finish();
      return;
    }
    var l2 = layer2();
    if (l2) {
      result.price = l2.price; result.currency = l2.currency;
      result.confidence = 'HIGH'; result.layer = 2;
      finish();
      return;
    }
    var l3 = layer3();
    if (l3 && !l3.tie) {
      result.price = l3.price; result.currency = l3.currency;
      result.confidence = l3.confidence || 'LOW'; result.layer = 3;
    }
  } catch (e) {}
  finish();
})();
"""
