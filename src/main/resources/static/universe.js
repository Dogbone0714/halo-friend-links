/*!
 * 友站宇宙 Friend Links Universe
 * 一個不依賴任何函式庫的力導向網絡圖。
 *
 * 用法：在任何頁面放上
 *   <div data-friend-universe data-api="/apis/api.universe.friendlink.run/v1alpha1"></div>
 *   <script src="/plugins/friend-links-universe/assets/static/universe.js" defer></script>
 */
(function () {
  'use strict';

  var DEFAULT_API = '/apis/api.universe.friendlink.run/v1alpha1';
  var reduceMotion = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  var COLORS = {
    self: '#fde68a',
    FOUND: '#5eead4',
    MISSING: '#f0abfc',
    UNKNOWN: '#94a3b8',
    UNREACHABLE: '#64748b',
    discovered: '#a5b4fc',
  };
  var EDGE_STYLE = {
    mutual: { color: 'rgba(94,234,212,0.75)', width: 1.6, dash: null },
    oneway: { color: 'rgba(240,171,252,0.55)', width: 1.1, dash: [5, 5] },
    unknown: { color: 'rgba(148,163,184,0.3)', width: 1, dash: [2, 6] },
    'friend-mutual': { color: 'rgba(165,180,252,0.5)', width: 1.1, dash: null },
    'friend-oneway': { color: 'rgba(165,180,252,0.25)', width: 0.9, dash: [3, 5] },
    discovered: { color: 'rgba(165,180,252,0.12)', width: 0.7, dash: null },
  };
  var STATUS_TEXT = {
    FOUND: '雙向互連',
    MISSING: '尚未回連本站',
    UNKNOWN: '尚未檢查',
    UNREACHABLE: '暫時無法連線',
  };

  function el(tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text != null) e.textContent = text;
    return e;
  }

  function hash(str) {
    var h = 2166136261;
    for (var i = 0; i < str.length; i++) {
      h ^= str.charCodeAt(i);
      h = Math.imul(h, 16777619);
    }
    return (h >>> 0) / 4294967295;
  }

  function radiusOf(n) {
    if (n.kind === 'self') return 26;
    if (n.kind === 'discovered') return 3 + Math.min(5, n.degree);
    return 11 + Math.min(9, Math.sqrt(n.degree || 1) * 2.2);
  }

  function Universe(root) {
    this.root = root;
    this.api = (root.getAttribute('data-api') || DEFAULT_API).replace(/\/+$/, '');
    this.nodes = [];
    this.edges = [];
    this.byId = {};
    this.view = { x: 0, y: 0, k: 1 };
    this.alpha = 1;
    this.hover = null;
    this.drag = null;
    this.pointers = {};
    this.particles = [];
    this.images = {};
    this.time = 0;
    this.build();
    this.load();
  }

  Universe.prototype.build = function () {
    var root = this.root;
    root.classList.add('fu-u');
    root.innerHTML = '';
    this.canvas = el('canvas', 'fu-u-canvas');
    this.canvas.setAttribute('role', 'img');
    this.canvas.setAttribute('aria-label', '友站宇宙網絡圖');
    this.tooltip = el('div', 'fu-u-tooltip');
    this.tooltip.hidden = true;
    this.stats = el('div', 'fu-u-stats');
    this.legend = el('div', 'fu-u-legend');
    this.legend.innerHTML =
      '<span><i style="background:' + COLORS.FOUND + '"></i>雙向互連</span>' +
      '<span><i style="background:' + COLORS.MISSING + '"></i>尚未回連</span>' +
      '<span><i style="background:' + COLORS.UNKNOWN + '"></i>未檢查 / 無法連線</span>' +
      '<span><i class="fu-u-dot" style="background:' + COLORS.discovered + '"></i>發現的星球</span>';
    var controls = el('div', 'fu-u-controls');
    var zoomIn = el('button', null, '+');
    var zoomOut = el('button', null, '−');
    var reset = el('button', null, '⟲');
    zoomIn.type = zoomOut.type = reset.type = 'button';
    zoomIn.title = '放大';
    zoomOut.title = '縮小';
    reset.title = '重設視角';
    controls.append(zoomIn, zoomOut, reset);
    this.status = el('div', 'fu-u-status', '正在探索宇宙…');
    root.append(this.canvas, this.stats, this.legend, controls, this.tooltip, this.status);

    var self = this;
    zoomIn.onclick = function () { self.zoomAt(1.3); };
    zoomOut.onclick = function () { self.zoomAt(1 / 1.3); };
    reset.onclick = function () { self.fit(); };

    this.ctx = this.canvas.getContext('2d');
    this.resize();
    if (window.ResizeObserver) {
      new ResizeObserver(function () { self.resize(); }).observe(root);
    } else {
      window.addEventListener('resize', function () { self.resize(); });
    }
    this.bindPointer();
    this.makeStars();
  };

  Universe.prototype.resize = function () {
    var rect = this.root.getBoundingClientRect();
    var dpr = Math.min(window.devicePixelRatio || 1, 2);
    this.w = Math.max(200, rect.width);
    this.h = Math.max(240, rect.height);
    this.dpr = dpr;
    this.canvas.width = Math.round(this.w * dpr);
    this.canvas.height = Math.round(this.h * dpr);
    this.canvas.style.width = this.w + 'px';
    this.canvas.style.height = this.h + 'px';
    this.makeStars();
    this.requestDraw();
  };

  Universe.prototype.makeStars = function () {
    var count = Math.round((this.w || 800) * (this.h || 500) / 2600);
    this.stars = [];
    for (var i = 0; i < count; i++) {
      this.stars.push({
        x: Math.random(), y: Math.random(),
        r: Math.random() * 1.2 + 0.2,
        p: Math.random() * Math.PI * 2,
        d: Math.random() * 0.6 + 0.2,
      });
    }
  };

  Universe.prototype.load = function () {
    var self = this;
    fetch(this.api + '/graph', { headers: { Accept: 'application/json' } })
      .then(function (r) {
        if (!r.ok) throw new Error('HTTP ' + r.status);
        return r.json();
      })
      .then(function (g) { self.setData(g); })
      .catch(function (e) {
        self.status.textContent = '宇宙暫時無法載入（' + e.message + '）';
      });
  };

  Universe.prototype.setData = function (g) {
    var self = this;
    var nodes = [g.self].concat(g.nodes || []);
    nodes.forEach(function (n, i) {
      var r0 = n.kind === 'self' ? 0 : n.kind === 'discovered' ? 380 : 200;
      var a = hash(n.id) * Math.PI * 2;
      var jitter = 0.75 + hash(n.id + '#') * 0.5;
      n.x = Math.cos(a) * r0 * jitter;
      n.y = Math.sin(a) * r0 * jitter;
      n.vx = 0;
      n.vy = 0;
      n.r = radiusOf(n);
      n.fixed = n.kind === 'self';
      n.links = [];
      self.byId[n.id] = n;
      if (n.logo) self.loadImage(n);
    });
    this.nodes = nodes;
    this.edges = (g.edges || []).filter(function (e) {
      var s = self.byId[e.source];
      var t = self.byId[e.target];
      if (!s || !t) return false;
      e.s = s;
      e.t = t;
      s.links.push(t);
      t.links.push(s);
      return true;
    });

    var st = g.stats || {};
    this.stats.innerHTML = '';
    [
      [st.friends || 0, '友站'],
      [st.mutual || 0, '雙向互連'],
      [st.friendToFriend || 0, '友站之間'],
      [st.discovered || 0, '發現的星球'],
    ].forEach(function (pair) {
      var item = el('div', 'fu-u-stat');
      item.append(el('b', null, String(pair[0])), el('span', null, pair[1]));
      self.stats.append(item);
    });

    if (nodes.length <= 1) {
      this.status.textContent = '宇宙還很安靜，等待第一位朋友';
    } else {
      this.status.hidden = true;
    }
    this.alpha = 1;
    for (var i = 0; i < 120; i++) this.tick();
    this.fit(true);
    this.loop();
  };

  Universe.prototype.loadImage = function (n) {
    var self = this;
    var img = new Image();
    img.referrerPolicy = 'no-referrer';
    img.decoding = 'async';
    img.onload = function () {
      n.img = img;
      self.requestDraw();
    };
    img.src = n.logo;
  };

  /* ---------- 物理模擬 ---------- */

  Universe.prototype.tick = function () {
    var nodes = this.nodes;
    var n = nodes.length;
    var alpha = this.alpha;
    var i, j, a, b, dx, dy, d2, d, f;

    // 斥力（節點數量通常不多，O(n²) 已足夠）
    for (i = 0; i < n; i++) {
      a = nodes[i];
      for (j = i + 1; j < n; j++) {
        b = nodes[j];
        dx = b.x - a.x;
        dy = b.y - a.y;
        d2 = dx * dx + dy * dy || 0.01;
        if (d2 > 250000) continue;
        var strength = (a.kind === 'discovered' || b.kind === 'discovered') ? 900 : 2600;
        f = (strength * alpha) / d2;
        d = Math.sqrt(d2);
        var minD = a.r + b.r + 6;
        if (d < minD) f += (minD - d) * 0.5;
        dx = (dx / d) * f;
        dy = (dy / d) * f;
        a.vx -= dx; a.vy -= dy;
        b.vx += dx; b.vy += dy;
      }
    }

    // 彈簧
    this.edges.forEach(function (e) {
      var rest = e.kind === 'discovered' ? 110 : e.kind.indexOf('friend-') === 0 ? 140 : 180;
      var k = e.kind === 'discovered' ? 0.015 : e.kind.indexOf('friend-') === 0 ? 0.02 : 0.04;
      dx = e.t.x - e.s.x;
      dy = e.t.y - e.s.y;
      d = Math.sqrt(dx * dx + dy * dy) || 0.01;
      f = (d - rest) * k * alpha;
      dx = (dx / d) * f;
      dy = (dy / d) * f;
      e.s.vx += dx; e.s.vy += dy;
      e.t.vx -= dx; e.t.vy -= dy;
    });

    // 向心力與移動
    for (i = 0; i < n; i++) {
      a = nodes[i];
      if (a.fixed || a === (this.drag && this.drag.node)) {
        a.vx = a.vy = 0;
        if (a.kind === 'self' && !this.drag) { a.x *= 0.9; a.y *= 0.9; }
        continue;
      }
      a.vx -= a.x * 0.004 * alpha;
      a.vy -= a.y * 0.004 * alpha;
      a.vx *= 0.6;
      a.vy *= 0.6;
      a.x += a.vx;
      a.y += a.vy;
    }
    this.alpha = Math.max(0, alpha * 0.985);
  };

  /* ---------- 視角 ---------- */

  Universe.prototype.fit = function (instant) {
    if (!this.nodes.length) return;
    var minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
    this.nodes.forEach(function (n) {
      minX = Math.min(minX, n.x - n.r); maxX = Math.max(maxX, n.x + n.r);
      minY = Math.min(minY, n.y - n.r); maxY = Math.max(maxY, n.y + n.r);
    });
    var pad = 40;
    var k = Math.min((this.w - pad * 2) / (maxX - minX || 1), (this.h - pad * 2) / (maxY - minY || 1));
    k = Math.max(0.2, Math.min(1.6, k));
    this.view = { k: k, x: this.w / 2 - ((minX + maxX) / 2) * k, y: this.h / 2 - ((minY + maxY) / 2) * k };
    this.requestDraw();
  };

  Universe.prototype.zoomAt = function (factor, sx, sy) {
    if (sx == null) { sx = this.w / 2; sy = this.h / 2; }
    var v = this.view;
    var k = Math.max(0.15, Math.min(5, v.k * factor));
    v.x = sx - ((sx - v.x) / v.k) * k;
    v.y = sy - ((sy - v.y) / v.k) * k;
    v.k = k;
    this.requestDraw();
  };

  Universe.prototype.toWorld = function (sx, sy) {
    return { x: (sx - this.view.x) / this.view.k, y: (sy - this.view.y) / this.view.k };
  };

  Universe.prototype.pick = function (sx, sy) {
    var p = this.toWorld(sx, sy);
    var best = null, bestD = Infinity;
    for (var i = this.nodes.length - 1; i >= 0; i--) {
      var n = this.nodes[i];
      var dx = n.x - p.x, dy = n.y - p.y;
      var d = Math.sqrt(dx * dx + dy * dy);
      var hit = n.r + 4 / this.view.k;
      if (d < hit && d < bestD) { best = n; bestD = d; }
    }
    return best;
  };

  /* ---------- 互動 ---------- */

  Universe.prototype.bindPointer = function () {
    var self = this;
    var c = this.canvas;
    function local(e) {
      var r = c.getBoundingClientRect();
      return { x: e.clientX - r.left, y: e.clientY - r.top };
    }
    c.addEventListener('pointerdown', function (e) {
      var p = local(e);
      self.pointers[e.pointerId] = p;
      c.setPointerCapture(e.pointerId);
      var ids = Object.keys(self.pointers);
      if (ids.length === 2) {
        var a = self.pointers[ids[0]], b = self.pointers[ids[1]];
        self.pinch = { d: Math.hypot(a.x - b.x, a.y - b.y) };
        self.drag = null;
        return;
      }
      var node = self.pick(p.x, p.y);
      self.drag = { node: node, start: p, last: p, moved: false };
    });
    c.addEventListener('pointermove', function (e) {
      var p = local(e);
      if (self.pointers[e.pointerId]) self.pointers[e.pointerId] = p;
      var ids = Object.keys(self.pointers);
      if (self.pinch && ids.length === 2) {
        var a = self.pointers[ids[0]], b = self.pointers[ids[1]];
        var d = Math.hypot(a.x - b.x, a.y - b.y);
        self.zoomAt(d / (self.pinch.d || d), (a.x + b.x) / 2, (a.y + b.y) / 2);
        self.pinch.d = d;
        return;
      }
      var drag = self.drag;
      if (drag) {
        if (Math.hypot(p.x - drag.start.x, p.y - drag.start.y) > 4) drag.moved = true;
        if (drag.node && drag.moved) {
          var w = self.toWorld(p.x, p.y);
          drag.node.x = w.x;
          drag.node.y = w.y;
          self.alpha = Math.max(self.alpha, 0.3);
          self.loop();
        } else if (!drag.node) {
          self.view.x += p.x - drag.last.x;
          self.view.y += p.y - drag.last.y;
          self.requestDraw();
        }
        drag.last = p;
        self.hideTooltip();
        return;
      }
      var hit = self.pick(p.x, p.y);
      if (hit !== self.hover) {
        self.hover = hit;
        c.style.cursor = hit ? 'pointer' : 'grab';
        self.requestDraw();
      }
      if (hit) self.showTooltip(hit, p); else self.hideTooltip();
    });
    function end(e) {
      delete self.pointers[e.pointerId];
      if (Object.keys(self.pointers).length < 2) self.pinch = null;
      var drag = self.drag;
      self.drag = null;
      if (drag && !drag.moved && drag.node && drag.node.url && e.type === 'pointerup') {
        if (e.pointerType === 'mouse' || self.hover === drag.node) {
          window.open(drag.node.url, '_blank', 'noopener');
        } else {
          // 觸控：第一次點擊先顯示資訊，再點一次才開啟
          self.hover = drag.node;
          self.showTooltip(drag.node, local(e));
          self.requestDraw();
        }
      }
    }
    c.addEventListener('pointerup', end);
    c.addEventListener('pointercancel', end);
    c.addEventListener('pointerleave', function (e) {
      if (e.pointerType === 'mouse') {
        self.hover = null;
        self.hideTooltip();
        self.requestDraw();
      }
    });
    c.addEventListener('wheel', function (e) {
      e.preventDefault();
      var p = local(e);
      self.zoomAt(Math.exp(-e.deltaY * 0.0015), p.x, p.y);
    }, { passive: false });
  };

  Universe.prototype.showTooltip = function (n, p) {
    var t = this.tooltip;
    t.innerHTML = '';
    t.append(el('strong', null, n.label || n.host));
    if (n.host && n.host !== n.label) t.append(el('span', 'fu-u-tip-host', n.host));
    var line;
    if (n.kind === 'self') line = '這裡是宇宙中心 · 連結 ' + n.degree + ' 顆星';
    else if (n.kind === 'discovered') line = '發現的星球 · ' + n.degree + ' 位朋友都連到它';
    else line = (STATUS_TEXT[n.backlink] || '') + (n.group ? ' · ' + n.group : '');
    t.append(el('span', 'fu-u-tip-status', line));
    t.hidden = false;
    var x = Math.min(p.x + 14, this.w - t.offsetWidth - 8);
    var y = Math.min(p.y + 14, this.h - t.offsetHeight - 8);
    t.style.transform = 'translate(' + Math.max(8, x) + 'px,' + Math.max(8, y) + 'px)';
  };

  Universe.prototype.hideTooltip = function () {
    this.tooltip.hidden = true;
  };

  /* ---------- 繪製 ---------- */

  Universe.prototype.requestDraw = function () {
    if (this.raf) return;
    var self = this;
    this.raf = requestAnimationFrame(function () {
      self.raf = null;
      self.draw();
    });
  };

  Universe.prototype.loop = function () {
    if (this.looping) return;
    this.looping = true;
    var self = this;
    function frame(ts) {
      self.time = ts / 1000;
      if (self.alpha > 0.004) self.tick();
      self.draw();
      if (!reduceMotion || self.alpha > 0.004) {
        requestAnimationFrame(frame);
      } else {
        self.looping = false;
      }
    }
    requestAnimationFrame(frame);
  };

  Universe.prototype.draw = function () {
    var ctx = this.ctx;
    var dpr = this.dpr;
    var v = this.view;
    var t = this.time;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, this.w, this.h);

    // 背景星空（輕微視差）
    for (var i = 0; i < this.stars.length; i++) {
      var s = this.stars[i];
      var tw = reduceMotion ? 0.7 : 0.45 + 0.4 * Math.sin(t * 1.3 + s.p);
      var sx = (s.x * this.w + v.x * s.d * 0.08) % this.w;
      var sy = (s.y * this.h + v.y * s.d * 0.08) % this.h;
      if (sx < 0) sx += this.w;
      if (sy < 0) sy += this.h;
      ctx.globalAlpha = tw * s.d;
      ctx.fillStyle = '#e0e7ff';
      ctx.fillRect(sx, sy, s.r, s.r);
    }
    ctx.globalAlpha = 1;

    ctx.setTransform(dpr * v.k, 0, 0, dpr * v.k, dpr * v.x, dpr * v.y);
    var focus = this.hover;
    var neighbor = null;
    if (focus) {
      neighbor = {};
      neighbor[focus.id] = true;
      focus.links.forEach(function (n) { neighbor[n.id] = true; });
    }

    // 連線
    var self = this;
    this.edges.forEach(function (e) {
      var style = EDGE_STYLE[e.kind] || EDGE_STYLE.unknown;
      var lit = focus && (e.s === focus || e.t === focus);
      ctx.globalAlpha = focus ? (lit ? 1 : 0.12) : 1;
      ctx.strokeStyle = style.color;
      ctx.lineWidth = (style.width * (lit ? 1.8 : 1)) / Math.sqrt(v.k);
      ctx.setLineDash(style.dash ? style.dash.map(function (x) { return x / v.k; }) : []);
      ctx.beginPath();
      ctx.moveTo(e.s.x, e.s.y);
      ctx.lineTo(e.t.x, e.t.y);
      ctx.stroke();

      // 雙向互連的線上會有光點來回流動
      if (!reduceMotion && (e.kind === 'mutual' || e.kind === 'friend-mutual')) {
        var speed = e.kind === 'mutual' ? 0.25 : 0.15;
        var phase = (t * speed + hash(e.source + e.target)) % 1;
        [phase, 1 - phase].forEach(function (p) {
          var px = e.s.x + (e.t.x - e.s.x) * p;
          var py = e.s.y + (e.t.y - e.s.y) * p;
          ctx.globalAlpha = focus ? (lit ? 1 : 0.1) : 0.9;
          ctx.fillStyle = e.kind === 'mutual' ? '#ccfbf1' : '#e0e7ff';
          ctx.beginPath();
          ctx.arc(px, py, 1.8 / Math.sqrt(v.k), 0, Math.PI * 2);
          ctx.fill();
        });
      }
    });
    ctx.setLineDash([]);

    // 節點
    var showLabels = v.k > 0.7;
    this.nodes.forEach(function (n) {
      var dim = focus && !neighbor[n.id];
      ctx.globalAlpha = dim ? 0.2 : 1;
      var color = n.kind === 'self' ? COLORS.self
        : n.kind === 'discovered' ? COLORS.discovered
        : COLORS[n.backlink] || COLORS.UNKNOWN;

      if (n.kind !== 'discovered') {
        var glow = ctx.createRadialGradient(n.x, n.y, n.r * 0.6, n.x, n.y, n.r * (n.kind === 'self' ? 3.2 : 2));
        glow.addColorStop(0, hexA(color, n.kind === 'self' ? 0.55 : 0.35));
        glow.addColorStop(1, hexA(color, 0));
        ctx.fillStyle = glow;
        ctx.beginPath();
        ctx.arc(n.x, n.y, n.r * (n.kind === 'self' ? 3.2 : 2), 0, Math.PI * 2);
        ctx.fill();
      }

      ctx.beginPath();
      ctx.arc(n.x, n.y, n.r, 0, Math.PI * 2);
      ctx.fillStyle = n.kind === 'discovered' ? color : '#0f172a';
      ctx.fill();

      if (n.img) {
        ctx.save();
        ctx.beginPath();
        ctx.arc(n.x, n.y, n.r - 2, 0, Math.PI * 2);
        ctx.clip();
        try {
          ctx.drawImage(n.img, n.x - n.r + 2, n.y - n.r + 2, (n.r - 2) * 2, (n.r - 2) * 2);
        } catch (err) { /* 圖片損壞 */ }
        ctx.restore();
      } else if (n.kind !== 'discovered') {
        ctx.fillStyle = color;
        ctx.font = '600 ' + Math.round(n.r * 0.95) + 'px system-ui, sans-serif';
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillText(firstChar(n.label || n.host || '?'), n.x, n.y + 1);
      }

      if (n.kind !== 'discovered') {
        ctx.lineWidth = (n === focus ? 3 : 2) / Math.sqrt(v.k);
        ctx.strokeStyle = color;
        ctx.beginPath();
        ctx.arc(n.x, n.y, n.r, 0, Math.PI * 2);
        ctx.stroke();
      }

      var labelVisible = n.kind === 'self' || n === focus ||
        (showLabels && n.kind === 'friend') || (focus && neighbor[n.id] && n.kind !== 'discovered');
      if (labelVisible) {
        var fs = (n.kind === 'self' ? 14 : 11.5) / Math.max(0.8, Math.sqrt(v.k));
        ctx.font = (n.kind === 'self' ? '700 ' : '500 ') + fs + 'px system-ui, sans-serif';
        ctx.textAlign = 'center';
        ctx.textBaseline = 'top';
        ctx.lineWidth = 3 / v.k;
        ctx.strokeStyle = 'rgba(2,6,23,0.85)';
        var text = truncate(n.label || n.host, 18);
        ctx.strokeText(text, n.x, n.y + n.r + 4 / v.k);
        ctx.fillStyle = dim ? '#64748b' : '#e2e8f0';
        ctx.fillText(text, n.x, n.y + n.r + 4 / v.k);
      }
    });
    ctx.globalAlpha = 1;
  };

  function hexA(hex, a) {
    var n = parseInt(hex.slice(1), 16);
    return 'rgba(' + (n >> 16) + ',' + ((n >> 8) & 255) + ',' + (n & 255) + ',' + a + ')';
  }

  function firstChar(s) {
    return Array.from(s)[0] || '?';
  }

  function truncate(s, max) {
    var chars = Array.from(s || '');
    return chars.length > max ? chars.slice(0, max - 1).join('') + '…' : chars.join('');
  }

  function mountAll() {
    document.querySelectorAll('[data-friend-universe]').forEach(function (root) {
      if (!root.__friendUniverse) root.__friendUniverse = new Universe(root);
    });
  }

  window.FriendUniverse = { mount: function (root) { return new Universe(root); }, mountAll: mountAll };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', mountAll);
  } else {
    mountAll();
  }
})();
