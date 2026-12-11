/* OTP Valid website. All codes shown here are made up and generated locally. */
(function () {
  'use strict';
  var reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  function code(seed, step) {
    var x = Math.imul(seed * 2654435761 + step * 40503, 2246822519) >>> 0;
    x = (x ^ (x >>> 13)) >>> 0;
    var s = String(x % 1000000);
    while (s.length < 6) s = '0' + s;
    return s.slice(0, 3) + ' ' + s.slice(3);
  }
  function fmt(t, n) { return t.replace('{n}', n); }

  /* live codes */
  var tickers = [];
  function tick() {
    var now = Date.now() / 1000, step = Math.floor(now / 30), left = 30 - Math.floor(now % 30);
    document.querySelectorAll('[data-code]').forEach(function (el) {
      var off = el.hasAttribute('data-next') ? 1 : 0;
      el.textContent = code(+el.getAttribute('data-code'), step + off);
    });
    document.querySelectorAll('[data-near]').forEach(function (el) { el.classList.toggle('on', left <= 5); });
    document.querySelectorAll('[data-left]').forEach(function (el) { el.textContent = fmt(el.getAttribute('data-left'), left); });
    document.querySelectorAll('.ring .p').forEach(function (el) { el.style.strokeDashoffset = (44 * (1 - left / 30)).toFixed(1); });
    tickers.forEach(function (f) { f(step, left); });
  }

  /* hero parallax */
  var hero = document.querySelector('.hero');
  if (hero && !reduce && window.matchMedia('(pointer: fine)').matches) {
    var layers = hero.querySelectorAll('[data-depth]'), raf = 0;
    hero.addEventListener('pointermove', function (e) {
      var r = hero.getBoundingClientRect();
      var nx = ((e.clientX - r.left) / r.width - 0.5) * 2, ny = ((e.clientY - r.top) / r.height - 0.5) * 2;
      cancelAnimationFrame(raf);
      raf = requestAnimationFrame(function () {
        layers.forEach(function (l) {
          var d = +l.getAttribute('data-depth'), rot = +(l.getAttribute('data-rot') || 0);
          var t = 'translate3d(' + (nx * d).toFixed(1) + 'px,' + (ny * d).toFixed(1) + 'px,0)';
          if (rot) t += ' perspective(1400px) rotateY(' + (-14 + nx * rot).toFixed(1) + 'deg) rotateX(' + (6 - ny * rot).toFixed(1) + 'deg)';
          l.style.transform = t;
        });
      });
    });
  }

  /* view picker */
  document.querySelectorAll('[data-views]').forEach(function (box) {
    var btns = box.querySelectorAll('[role=tab]'), imgs = box.querySelectorAll('.scr img'), txt = box.querySelector('.tabtext'), ph = box.querySelector('.phone');
    function pick(i, focus) {
      btns.forEach(function (b, j) { b.setAttribute('aria-selected', i === j); b.tabIndex = i === j ? 0 : -1; });
      imgs.forEach(function (im, j) { im.classList.toggle('on', i === j); });
      txt.textContent = btns[i].getAttribute('data-text');
      ph.classList.toggle('light', btns[i].hasAttribute('data-light'));
      if (focus) btns[i].focus();
    }
    btns.forEach(function (b, i) {
      b.addEventListener('click', function () { pick(i); });
      b.addEventListener('keydown', function (e) {
        if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') { e.preventDefault(); pick((i + (e.key === 'ArrowRight' ? 1 : btns.length - 1)) % btns.length, true); }
      });
    });
  });

  /* language menu: close on outside click / Escape */
  var lang = document.querySelector('details.lang');
  if (lang) {
    document.addEventListener('click', function (e) { if (lang.open && !lang.contains(e.target)) lang.open = false; });
    document.addEventListener('keydown', function (e) { if (e.key === 'Escape' && lang.open) { lang.open = false; lang.querySelector('summary').focus(); } });
  }

  /* live demo */
  var dataEl = document.getElementById('demo-data'), demo = document.querySelector('.dphone');
  if (dataEl && demo) {
    var D = JSON.parse(dataEl.textContent), T = D.t;
    var all = [];
    D.folders.forEach(function (f) { f.items.forEach(function (a) { all.push({ name: a[0], mail: a[1], folder: f.name }); }); });
    var st = { folder: null, q: '', pinned: D.pinned.slice(), flashed: '' };
    var tints = ['#1F3348', '#2B2440', '#1E3A33', '#3A2B1F', '#24303A'];
    var $ = function (s) { return demo.querySelector(s); };
    var list = $('.dlist'), title = $('.dtitle'), back = $('.dback'), input = $('input'), toast = $('.dtoast'), toastTxt = $('.dtoast span'), tt;
    var pinSvg = '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round" aria-hidden="true"><path d="M12 17v5M8 3h8l-1 6 3 4H6l3-4z"/></svg>';
    var folderSvg = '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#9AA3AD" stroke-width="1.8" stroke-linejoin="round" aria-hidden="true"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/></svg>';
    function say(m) { toastTxt.textContent = m; toast.classList.add('on'); clearTimeout(tt); tt = setTimeout(function () { toast.classList.remove('on'); }, 1600); }
    function el(tag, cls, text) { var e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; }
    var step = 0;
    function row(a, showFolder) {
      var i = all.indexOf(a), pinned = st.pinned.indexOf(a.name) >= 0;
      var r = el('div', 'drow' + (st.flashed === a.name ? ' flash' : ''));
      var b = el('button', 'main'); b.type = 'button'; b.setAttribute('aria-label', a.name + ', ' + T.d_copy);
      var av = el('span', 'av', a.name.charAt(0)); av.style.background = tints[i % tints.length];
      var nm = el('span', 'nm', a.name); var sm = el('small', null, showFolder ? a.mail + ' · ' + a.folder : a.mail); nm.appendChild(sm);
      var cd = el('span', 'cd', code(i + 101, step)); cd.setAttribute('data-code', i + 101);
      b.append(av, nm, cd);
      b.addEventListener('click', function () { st.flashed = a.name; render(); say(T.d_copied); });
      var p = el('button', 'pinb'); p.type = 'button'; p.innerHTML = pinSvg; p.setAttribute('aria-pressed', pinned); p.setAttribute('aria-label', pinned ? T.d_unpin : T.d_pin);
      p.addEventListener('click', function () {
        st.pinned = pinned ? st.pinned.filter(function (n) { return n !== a.name; }) : st.pinned.concat([a.name]);
        render(); say(pinned ? T.d_unpin_done : T.d_pin_done);
      });
      r.append(b, p);
      return r;
    }
    function group(label, rows) {
      var frag = document.createDocumentFragment();
      frag.appendChild(el('div', 'dlabel', label));
      var g = el('div', 'dgroup'); rows.forEach(function (x) { g.appendChild(x); }); frag.appendChild(g);
      return frag;
    }
    function render() {
      var q = st.q.trim().toLowerCase(), searching = q.length > 0;
      list.textContent = '';
      back.hidden = !(st.folder && !searching);
      title.textContent = searching ? T.d_title_search : (st.folder || 'Vault');
      if (searching) {
        var hits = all.filter(function (a) { return (a.name + ' ' + a.mail + ' ' + a.folder).toLowerCase().indexOf(q) >= 0; });
        var rows = hits.map(function (a) { return row(a, true); });
        if (!rows.length) rows = [el('div', 'dlabel', T.d_nohits)];
        list.appendChild(group(hits.length + ' ' + T.d_hits, rows));
      } else if (st.folder) {
        var items = all.filter(function (a) { return a.folder === st.folder; });
        list.appendChild(group(items.length + ' ' + T.d_accounts, items.map(function (a) { return row(a); })));
      } else {
        var pins = all.filter(function (a) { return st.pinned.indexOf(a.name) >= 0; });
        if (pins.length) list.appendChild(group(T.d_pinned, pins.map(function (a) { return row(a); })));
        var frs = D.folders.map(function (f) {
          var b = el('button', 'frow'); b.type = 'button';
          b.innerHTML = folderSvg; b.append(el('span', null, f.name), el('em', null, String(f.items.length)));
          b.addEventListener('click', function () { st.folder = f.name; render(); list.scrollTop = 0; });
          return b;
        });
        list.appendChild(group(T.d_folders, frs));
      }
    }
    back.addEventListener('click', function () { st.folder = null; render(); back.blur(); });
    input.addEventListener('input', function () { st.q = input.value; render(); });
    tickers.push(function (s) { step = s; });
    step = Math.floor(Date.now() / 30000);
    render();
  }

  tick();
  setInterval(tick, 1000);
})();
