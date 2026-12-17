(function () {
  'use strict';
  if (window.__tsuyuSnifferInstalled) { if (window.__tsuyuSnifferScan) window.__tsuyuSnifferScan(); return; }
  window.__tsuyuSnifferInstalled = true;
  var seen = Object.create(null);
  var media = /\.(m3u8|mpd|mp4|m4v|webm|mkv|ts|m4s|mp4a|m4a)(?:[?#;]|$)/i;
  var directConfigUrl = /(?:https?:)?\/\/[^\s"'<>\\]+?\.(?:m3u8|mpd|mp4|m4v|webm|mkv)(?:[?#][^\s"'<>\\]*)?/ig;
  var dataAttributes = ['data-src', 'data-file', 'data-url', 'data-hls', 'data-dash', 'data-manifest', 'data-source'];

  function decodeText(value) {
    return String(value || '')
      .replace(/\\+u003a/ig, ':')
      .replace(/\\+u002f/ig, '/')
      .replace(/\\+u0026/ig, '&')
      .replace(/\\+u003d/ig, '=')
      .replace(/\\+x3a/ig, ':')
      .replace(/\\+x2f/ig, '/')
      .replace(/\\+x26/ig, '&')
      .replace(/\\+\//g, '/')
      .replace(/\\+"/g, '"')
      .replace(/&amp;/ig, '&')
      .replace(/&quot;/ig, '"')
      .replace(/&#x26;/ig, '&');
  }

  function qualityNear(text, start, end) {
    var containerStart = Math.max(text.lastIndexOf('{', start), text.lastIndexOf('[', start), text.lastIndexOf(';', start));
    var before = text.substring(Math.max(containerStart + 1, start - 180), start);
    var afterLimit = Math.min(text.length, end + 70);
    ['}', ']', ';'].forEach(function (delimiter) {
      var boundary = text.indexOf(delimiter, end);
      if (boundary >= 0 && boundary < afterLimit) afterLimit = boundary;
    });
    var after = text.substring(end, afterLimit);
    var namedPattern = /(?:quality|resolution|height|label|res)\s*["']?\s*[:=]\s*["']?\s*(2160|1440|1080|720|576|480|360|240)(?:p)?/ig;
    var numericKeyPattern = /(?:^|[^0-9])["']?(2160|1440|1080|720|576|480|360|240)(?:p)?["']?\s*[:=]/ig;
    function lastQuality(pattern, value) {
      pattern.lastIndex = 0;
      var match, quality = '';
      while ((match = pattern.exec(value)) !== null) quality = match[1] + 'p';
      return quality;
    }
    function firstQuality(pattern, value) {
      pattern.lastIndex = 0;
      var match = pattern.exec(value);
      return match ? match[1] + 'p' : '';
    }
    return lastQuality(namedPattern, before) || lastQuality(numericKeyPattern, before)
      || firstQuality(namedPattern, after);
  }

  function send(kind, value, mime, quality) {
    try {
      if (!window.TsuyuBridge || !value) return;
      var raw = decodeText(value);
      if (raw.indexOf('blob:') === 0) { if (kind !== 'segment') window.TsuyuBridge.onUnsupported('blob'); return; }
      if (raw.indexOf('data:') === 0 || raw.indexOf('javascript:') === 0) return;
      var url = new URL(raw, location.href);
      if (url.protocol !== 'https:') return;
      var key = url.href + '|' + (mime || '') + '|' + (quality || '');
      if (seen[key]) return;
      seen[key] = true;
      window.TsuyuBridge.onStream(JSON.stringify({
        url: url.href,
        mime: mime || '',
        quality: quality || '',
        referer: location.href,
        origin: location.origin
      }));
    } catch (_) { }
  }

  function inspect(value, mime, quality) {
    if (!value) return;
    var raw = decodeText(value);
    if (raw.indexOf('blob:') === 0) { send('media', raw, mime, quality); return; }
    if (media.test(raw) || /[?&](?:format|type|mime)=(?:hls|dash|m3u8|mpd|mp4|webm|mkv)/i.test(raw)
        || /[?&](?:file|url|src|source|manifest|playlist|stream|video|media)=/i.test(raw)) {
      send('media', raw, mime, quality);
    } else if (mime && /mpegurl|dash|video\/(mp4|webm|x-matroska)|video\/mp2t|video\/iso\.segment/i.test(mime)) {
      send('media', raw, mime, quality);
    }
  }

  function scanConfigText(rawText) {
    try {
      if (!rawText || rawText.length > 512000) return;
      var text = decodeText(rawText);
      directConfigUrl.lastIndex = 0;
      var match;
      while ((match = directConfigUrl.exec(text)) !== null) {
        var value = match[0].replace(/[,;)}\]]+$/, '');
        inspect(value, '', qualityNear(text, match.index, directConfigUrl.lastIndex));
      }
    } catch (_) { }
  }

  function scan(root) {
    try {
      if (!root) return;
      var list = root.querySelectorAll
        ? root.querySelectorAll('video, audio, source, script, [data-src], [data-file], [data-url], [data-hls], [data-dash], [data-manifest], [data-source]')
        : [];
      for (var i = 0; i < list.length; i++) {
        var node = list[i];
        if (node.tagName === 'SCRIPT') {
          scanConfigText(node.textContent || node.innerText || '');
          continue;
        }
        if (node.src) inspect(node.src, node.type || '');
        if (node.currentSrc) inspect(node.currentSrc, node.type || '');
        var src = node.getAttribute && node.getAttribute('src');
        if (src) inspect(src, node.getAttribute('type') || '');
        for (var a = 0; a < dataAttributes.length; a++) {
          var dataValue = node.getAttribute && node.getAttribute(dataAttributes[a]);
          if (dataValue) inspect(dataValue, node.getAttribute('type') || '');
        }
        if (node.tagName === 'VIDEO' && node.mediaKeys && window.TsuyuBridge) window.TsuyuBridge.onUnsupported('drm');
      }
      if (root === document) {
        for (var j = 0; j < window.frames.length; j++) {
          try {
            if (window.frames[j].__tsuyuSnifferScan) window.frames[j].__tsuyuSnifferScan();
            else scan(window.frames[j].document);
          } catch (_) { }
        }
      }
    } catch (_) { }
  }

  window.__tsuyuSnifferScan = function () { scan(document); };
  try {
    var fetch = window.fetch;
    if (fetch) window.fetch = function (input, init) {
      var url = typeof input === 'string' ? input : input && input.url;
      inspect(url);
      return fetch.apply(this, arguments).then(function (response) {
        try { var mime = response.headers && response.headers.get('content-type'); if (mime) inspect(response.url || url, mime); } catch (_) { }
        return response;
      });
    };
  } catch (_) { }
  try {
    var open = XMLHttpRequest.prototype.open;
    var sendRequest = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.open = function (method, url) { try { this.__tsuyuUrl = url; inspect(url); } catch (_) { } return open.apply(this, arguments); };
    XMLHttpRequest.prototype.send = function () {
      try { var xhr = this; xhr.addEventListener('load', function () { try { inspect(xhr.responseURL || xhr.__tsuyuUrl, xhr.getResponseHeader('content-type')); } catch (_) { } }); } catch (_) { }
      return sendRequest.apply(this, arguments);
    };
  } catch (_) { }
  try {
    var descriptor = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'src');
    if (descriptor && descriptor.set) Object.defineProperty(HTMLMediaElement.prototype, 'src', { configurable: true, enumerable: descriptor.enumerable, get: descriptor.get, set: function (value) { inspect(value); return descriptor.set.call(this, value); } });
  } catch (_) { }
  try {
    var setAttribute = Element.prototype.setAttribute;
    Element.prototype.setAttribute = function (name, value) {
      var attr = String(name).toLowerCase();
      if (attr === 'src' && /^(VIDEO|AUDIO|SOURCE)$/i.test(this.tagName)) inspect(value, this.getAttribute('type'));
      if (dataAttributes.indexOf(attr) >= 0) inspect(value, this.getAttribute('type'));
      return setAttribute.apply(this, arguments);
    };
  } catch (_) { }
  try {
    document.addEventListener('play', function (event) {
      var node = event.target;
      if (node && /^(VIDEO|AUDIO)$/i.test(node.tagName)) {
        inspect(node.currentSrc || node.src);
        if (window.TsuyuBridge) window.TsuyuBridge.onPlayback('play');
      }
    }, true);
    document.addEventListener('pause', function (event) { if (event.target && /^(VIDEO|AUDIO)$/i.test(event.target.tagName) && window.TsuyuBridge) window.TsuyuBridge.onPlayback('pause'); }, true);
    document.addEventListener('ended', function (event) { if (event.target && /^(VIDEO|AUDIO)$/i.test(event.target.tagName) && window.TsuyuBridge) window.TsuyuBridge.onPlayback('ended'); }, true);
    document.addEventListener('encrypted', function () { if (window.TsuyuBridge) window.TsuyuBridge.onUnsupported('drm'); }, true);
    document.addEventListener('webkitneedkey', function () { if (window.TsuyuBridge) window.TsuyuBridge.onUnsupported('drm'); }, true);
  } catch (_) { }
  try {
    var scanTimer = 0;
    var scheduleScan = function () {
      if (scanTimer) return;
      scanTimer = setTimeout(function () { scanTimer = 0; scan(document); }, 350);
    };
    new MutationObserver(scheduleScan).observe(document, {subtree: true, childList: true, attributes: true, attributeFilter: ['src', 'type', 'data-src', 'data-file', 'data-url', 'data-hls', 'data-dash', 'data-manifest', 'data-source']});
  } catch (_) { }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', function () { scan(document); }); else scan(document);
})();
