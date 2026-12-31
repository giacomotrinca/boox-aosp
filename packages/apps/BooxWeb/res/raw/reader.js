// Finds the article of a page and returns a page of its own with only that, or null. Run in the page itself.
(function () {
    var len = function (e) { return (e.innerText || '').trim().length; };
    var esc = function (s) { return String(s || '').replace(/[&<>"]/g, function (c) { return '&#' + c.charCodeAt(0) + ';'; }); };
    var meta = function (n) {
        var e = document.querySelector('meta[property="' + n + '"],meta[name="' + n + '"]');
        return e ? e.content : '';
    };
    var points = new Map();
    document.querySelectorAll('p,pre,blockquote').forEach(function (p) {
        var n = len(p), l = 0;
        if (n < 40) return;
        p.querySelectorAll('a').forEach(function (a) { l += len(a); });
        var s = (1 + Math.min(n / 100, 5) + p.innerText.split(/[,;]/).length - 1) * (1 - Math.min(1, l / n));
        for (var e = p.parentElement, i = 1; e && i < 4; e = e.parentElement, i++) points.set(e, (points.get(e) || 0) + s / i);
    });
    var best = null, most = 0;
    points.forEach(function (s, e) {
        if (/comment|footer|sidebar|related|nav/i.test(e.id + ' ' + e.getAttribute('class'))) s *= .3;
        if (e.matches('article,main,[role=main]')) s *= 1.3;
        if (s > most) { most = s; best = e; }
    });
    if (!best || len(best) < 500) return null;
    var around = best.closest('article');
    if (around && len(around) < 3 * len(best)) best = around;

    var old = best.querySelectorAll('*'), copy = best.cloneNode(true), now = copy.querySelectorAll('*'), drop = [];
    for (var i = 0; i < old.length; i++) {
        var o = old[i], e = now[i], tag = o.tagName.toLowerCase();
        var formula = o.closest('math,.katex,mjx-container');
        if (!formula && getComputedStyle(o).display === 'none') { drop.push(e); continue; }
        if (formula && !o.closest('math') && !o.querySelector('math') && o !== formula) { drop.push(e); continue; }
        if (/^(script|style|noscript|iframe|object|embed|form|button|input|select|textarea|nav|aside|footer|video|audio|link|meta|base)$/.test(tag)
            || !formula && /(^|[\s_-])(share|social|related|promo|newsletter|cookie|advert|ads?|mw-editsection)([\s_-]|$)/i.test(o.id + ' ' + o.getAttribute('class'))) { drop.push(e); continue; }
        var keep = { href: tag === 'a' && /^https?:/.test(o.href) ? o.href : null, colspan: o.getAttribute('colspan'), rowspan: o.getAttribute('rowspan') };
        if (tag === 'img') {
            keep.src = o.currentSrc || o.getAttribute('data-src') || o.src;
            keep.alt = o.alt;
            if (/math/i.test(o.className)) keep.style = o.getAttribute('style');
            else if (o.naturalWidth > 1 && o.naturalWidth < 40) { drop.push(e); continue; }
        }
        if (o.closest('math,svg')) { // drawings and formulas need their own attributes, but no commands
            Array.from(e.attributes).forEach(function (a) { if (/^on|href$/i.test(a.name)) e.removeAttribute(a.name); });
            continue;
        }
        Array.from(e.attributes).forEach(function (a) { e.removeAttribute(a.name); });
        for (var k in keep) if (keep[k]) e.setAttribute(k, keep[k]);
    }
    drop.forEach(function (e) { e.remove(); });
    var h1 = document.querySelector('h1');
    var title = meta('og:title') || h1 && h1.innerText || document.title;
    copy.querySelectorAll('h1').forEach(function (h) { h.remove(); });
    var by = [meta('author') || meta('article:author'), meta('og:site_name') || location.hostname].filter(function (s) { return s && !/^https?:/.test(s); }).join(' · ');
    return '<!DOCTYPE html><html lang="' + esc(document.documentElement.lang) + '"><head><meta charset="utf-8">'
        + '<meta http-equiv="Content-Security-Policy" content="default-src \'none\'; img-src * data:; style-src \'unsafe-inline\'; font-src https://font.booxaosp.invalid">'
        + '<meta name="viewport" content="width=device-width,initial-scale=1"><title>' + esc(title) + '</title><style>'
        + '@font-face{font-family:Boox;src:url(https://font.booxaosp.invalid/atkinson.ttf);font-weight:200 800}'
        + 'body{font:400 23px/1.5 Boox,sans-serif;color:#000;background:#fff;max-width:36em;margin:48px auto 96px;padding:0 48px;hyphens:auto;overflow-wrap:break-word}'
        + 'h1{font-size:1.9em;line-height:1.15;font-weight:600;margin:0 0 .3em;hyphens:manual}h2{font-size:1.35em;font-weight:600}h3,h4{font-size:1.1em;font-weight:600}'
        + '.by{border-bottom:1.5px solid #000;padding-bottom:1em;margin-bottom:1.5em}a{color:#000;text-underline-offset:.15em}'
        + 'img,svg{max-width:100%;height:auto}figure{margin:1.5em 0}figcaption{font-size:.85em}pre{white-space:pre-wrap;font-size:.8em;border:1px solid #000;padding:1em}'
        + 'blockquote{margin:1em 0;padding-left:1em;border-left:3px solid #000}table{border-collapse:collapse;font-size:.85em}td,th{border:1px solid #000;padding:.3em .5em}'
        + '</style></head><body><h1>' + esc(title) + '</h1><div class="by">' + esc(by) + '</div>' + copy.innerHTML + '</body></html>';
})()
