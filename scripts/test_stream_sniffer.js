#!/usr/bin/env node
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

const script = fs.readFileSync('android/app/src/main/assets/stream_sniffer.js', 'utf8');
function setup() {
  const streams = [];
  const unsupported = [];
  const playback = [];
  const events = new Map();
  const window = { frames: [] };
  const nodes = [];
  const document = {
    readyState: 'loading',
    addEventListener(name, callback) { events.set(name, callback); },
    querySelectorAll() { return nodes; },
  };
  window.TsuyuBridge = {
    onStream(value) { streams.push(JSON.parse(value)); },
    onUnsupported(value) { unsupported.push(value); },
    onPlayback(value) { playback.push(value); },
  };
  function Element() {}
  Element.prototype.setAttribute = function () {};
  function HTMLMediaElement() {}
  Object.defineProperty(HTMLMediaElement.prototype, 'src', { configurable: true, get() { return this.value; }, set(value) { this.value = value; } });
  function XMLHttpRequest() { this.events = {}; }
  XMLHttpRequest.prototype.open = function (method, url) { this.url = url; };
  XMLHttpRequest.prototype.send = function () {};
  XMLHttpRequest.prototype.addEventListener = function (name, callback) { this.events[name] = callback; };
  XMLHttpRequest.prototype.getResponseHeader = function () { return 'application/vnd.apple.mpegurl'; };
  const context = { window, document, URL, Element, HTMLMediaElement, XMLHttpRequest,
    location: { href: 'https://player.example/frame', origin: 'https://player.example' },
    MutationObserver: class { observe() {} },
    fetch: async (url) => ({ url, headers: { get: () => 'video/mp4' } }),
  };
  window.fetch = context.fetch;
  vm.runInNewContext(script, context);
  return { context, window, document, nodes, streams, unsupported, playback, events };
}

async function run() {
  const s = setup();
  const media = new s.context.HTMLMediaElement();
  media.src = 'https://cdn.example/master.m3u8';
  assert.equal(s.streams[0].url, 'https://cdn.example/master.m3u8');
  assert.equal(s.streams[0].referer, 'https://player.example/frame');
  assert.equal(s.streams[0].origin, 'https://player.example');
  media.src = 'blob:https://player.example/123';
  assert(s.unsupported.includes('blob'));
  media.src = 'http://cdn.example/movie.mp4';
  assert.equal(s.streams.length, 1);

  const xhr = new s.context.XMLHttpRequest();
  xhr.open('GET', 'https://cdn.example/stream');
  xhr.send();
  xhr.responseURL = 'https://cdn.example/stream';
  xhr.events.load();
  assert(s.streams.some(item => item.url === 'https://cdn.example/stream' && item.mime === 'application/vnd.apple.mpegurl'));

  await s.window.fetch('https://cdn.example/other');
  assert(s.streams.some(item => item.url === 'https://cdn.example/other' && item.mime === 'video/mp4'));

  s.nodes.push({ tagName: 'VIDEO', src: 'https://cdn.example/movie.webm', currentSrc: '', getAttribute() { return ''; }, mediaKeys: {} });
  s.nodes.push({ tagName: 'SCRIPT', textContent: String.raw`window.player={hlsSource:[{quality:"1080p",src:"https:\/\/cdn.example\/master.m3u8?token=a\u0026lang=ru"},{quality:"720p",src:"https:\/\/cdn.example\/720/index.m3u8"},{src:"https:\/\/cdn.example\/unrated.mp4"},{"480":"https:\/\/cdn.example\/mapped/playlist.m3u8"},{src:"https:\/\/cdn.example\/trailing.mp4",quality:"360p"}]};`, getAttribute() { return ''; } });
  s.nodes.push({ tagName: 'SCRIPT', textContent: String.raw`window.escaped={src:'https\u003a\u002f\u002fcdn.example/escaped.mp4'};`, getAttribute() { return ''; } });
  s.nodes.push({ tagName: 'DIV', getAttribute(name) { return name === 'data-hls' ? 'https://cdn.example/480/playlist.m3u8' : ''; } });
  s.window.__tsuyuSnifferScan();
  assert(s.streams.some(item => item.url === 'https://cdn.example/movie.webm'));
  assert(s.unsupported.includes('drm'));
  assert(s.streams.some(item => item.url === 'https://cdn.example/master.m3u8?token=a&lang=ru' && item.quality === '1080p'));
  assert(s.streams.some(item => item.url === 'https://cdn.example/720/index.m3u8' && item.quality === '720p'));
  assert(s.streams.some(item => item.url === 'https://cdn.example/unrated.mp4' && item.quality === ''));
  assert(s.streams.some(item => item.url === 'https://cdn.example/mapped/playlist.m3u8' && item.quality === '480p'));
  assert(s.streams.some(item => item.url === 'https://cdn.example/trailing.mp4' && item.quality === '360p'));
  assert(s.streams.some(item => item.url === 'https://cdn.example/escaped.mp4'));
  assert(s.streams.some(item => item.url === 'https://cdn.example/480/playlist.m3u8'));
  s.events.get('play')({ target: { tagName: 'VIDEO', currentSrc: 'https://cdn.example/movie.webm' } });
  assert.deepEqual(s.playback, ['play']);
  vm.runInNewContext(script, s.context);
  assert.equal(s.streams.filter(item => item.url === 'https://cdn.example/movie.webm').length, 1);
  console.log('stream sniffer: player config and DOM source cases passed');
}
run().catch(error => { console.error(error); process.exitCode = 1; });
