/* La vetrina: il telefono dell'apertura e le carte che entrano da destra.

   Due scorrimenti separati (Luca, 08/11): il dito sullo schermo del telefono passa le schermate delle funzionalità, il dito
   fuori scorre la pagina. Lo schermo è un carosello verticale: ogni schermata è alta quanto lo schermo del telefono e uno
   scorrimento porta alla successiva (scroll-snap del browser, a pagine: è lo scorrimento nativo, il più fluido
   sull'iPhone).

   Il telefono entra inclinato a destra e si raddrizza quando è tutto in vista; quando la pagina scorre oltre, si inclina
   a sinistra, dalla parte opposta. Dritto, compaiono l'avviso sopra e il dito sullo schermo; il dito sparisce al primo
   tocco. La pagina si ferma per forza dove il telefono è dritto, sempre nello stesso punto (vedi «il fermo»).

   Per la fluidità si muovono solo trasformazioni e trasparenze, le misure si prendono una volta e un valore si riscrive
   solo se è cambiato. Senza questo file la pagina resta ferma e giusta: il telefono di sbieco con la home, e le carte al
   loro posto (landing.css). Con il movimento ridotto il file non fa niente. */
(function () {
  if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  var film = document.querySelector('.lp-film');
  if (!film) return;
  // Da qui in poi lo schermo del telefono scorre e le carte le muove questo file, non più il foglio di stile.
  document.documentElement.classList.add('lp-js');

  function clamp(v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
  function ease(t) { return 1 - Math.pow(1 - t, 3); }

  var device = film.querySelector('.lp-device');
  var view = film.querySelector('.lp-device__view');
  var slides = [].slice.call(view.querySelectorAll('.lp-slide'));
  var shots = [].slice.call(view.querySelectorAll('img'));
  var note = film.querySelector('.lp-film__note');
  var finger = film.querySelector('.lp-touch');
  var narrow = window.matchMedia('(max-width: 860px)');
  var blocks = [].slice.call(document.querySelectorAll('.lp-cards, .lp-steps, .lp-facts'))
    .filter(function (el) { return !film.contains(el); });
  // La strada delle carte è quella del foglio di stile (--lp-arrivo), che la usa quando questo file non c'è.
  var travel = parseFloat(getComputedStyle(document.body).getPropertyValue('--lp-arrivo')) || 0;

  // ---------- le misure, prese una volta ----------
  var vh = 0, vw = 0, page = 1, blockTops = [], deviceTop = 0, deviceH = 0, navH = 0, noteAbove = 0;
  var yLo = 0, yHi = 0, yStop = 0;
  function measure() {
    vh = window.innerHeight; vw = window.innerWidth;
    var y0 = window.scrollY;
    page = Math.max(1, view.clientHeight);
    var saved = device.style.transform;
    device.style.transform = 'none';
    var r = device.getBoundingClientRect();
    device.style.transform = saved;
    deviceTop = r.top + y0; deviceH = r.height;
    var nav = document.querySelector('.lp-nav');
    navH = nav ? nav.offsetHeight : 60;
    // Dritto vuol dire telefono e avviso sopra tutti e due in vista: in alto conta l'avviso.
    noteAbove = note ? Math.max(0, r.top - note.getBoundingClientRect().top) : 0;
    // La zona dritta, in posizioni della pagina, con le stesse soglie dell'inclinazione qui sotto.
    yLo = deviceTop + deviceH - vh - 12;
    yHi = deviceTop - noteAbove - navH + 12;
    if (yLo > yHi) yLo = yHi = Math.round((yLo + yHi) / 2);
    // Il punto del fermo, sempre lo stesso da sopra e da sotto: l'avviso 16 punti sotto la barra, il telefono intero sotto.
    yStop = Math.round(Math.min(yHi, Math.max(yLo, deviceTop - noteAbove - navH - 16)));
    blockTops = blocks.map(function (el) { return el.getBoundingClientRect().top + y0; });
  }

  var last = new Map();
  function put(el, key, value) {
    var k = last.get(el);
    if (!k) { k = {}; last.set(el, k); }
    if (k[key] === value) return;
    k[key] = value;
    el.style[key] = value;
  }
  function tilt(u, side) {   // side: 1 inclinato a destra (come all'apertura), -1 a sinistra
    return 'rotateY(' + (-24 * u * side).toFixed(2) + 'deg) rotateX(' + (14 * u).toFixed(2) + 'deg) rotateZ('
      + (6 * u * side).toFixed(2) + 'deg)';
  }
  function slideNow() { return Math.max(0, Math.min(slides.length - 1, Math.round(view.scrollTop / page))); }

  var startedAt = performance.now();
  var lastStraight = null, touched = false;
  function frame(now) {
    queued = false;
    var py = window.scrollY;

    // ---------- il fermo: la pagina che entra nella zona dritta, da sopra o da sotto, anche saltandola ----------
    // Un salto da un collegamento della pagina non si ferma: finché la pagina scorre è ancora il salto (vedi leap).
    var leaping = now < leapUntil;
    if (leaping && lastPy !== null && py !== lastPy) leapUntil = now + 250;
    if (lastPy !== null && armed && !leaping && ((lastPy < yLo && py >= yLo) || (lastPy > yHi && py <= yHi))) py = stopAt(now);
    else if (locked && py !== lockY) { window.scrollTo({ top: lockY, behavior: 'instant' }); py = lockY; }
    if (py < yLo - 60 || py > yHi + 60) armed = true;
    lastPy = py;

    // ---------- il telefono: a destra entrando, dritto tutto in vista, a sinistra uscendo ----------
    var top = deviceTop - py, bottom = top + deviceH, range = vh * 0.35;
    var uIn = clamp((bottom - vh - 12) / range);
    var uOut = clamp((navH - 12 - (top - noteAbove)) / range);
    if (!narrow.matches) {                               // sul computer: si raddrizza da solo all'apertura
      var k0 = clamp((now - startedAt - 350) / 900);
      uIn = Math.max(uIn, 1 - ease(k0));
      if (k0 < 1) ask();
    }
    var tf = uOut > uIn ? tilt(uOut, -1) : uIn > 0.002 ? tilt(uIn, 1) : 'none';
    put(device, 'transform', tf);
    var straight = tf === 'none';
    if (straight !== lastStraight) {
      if (note) note.classList.toggle('is-on', straight);
      if (!straight) touched = false;
      lastStraight = straight;
    }
    if (finger) finger.classList.toggle('is-on', straight && !touched);

    // ---------- le carte, a file intere ----------
    for (var b = 0; b < blocks.length; b++) {
      var t = clamp((vh - (blockTops[b] - py)) / (0.34 * vh));
      var e = ease(t);
      put(blocks[b], 'opacity', t >= 1 ? '' : e.toFixed(3));
      put(blocks[b], 'transform', t >= 1 ? '' : 'translate3d(' + (travel * (1 - e)).toFixed(1) + 'px,0,0)');
    }
  }

  /* ---------- il fermo ----------
     La pagina si ferma per forza dove il telefono è dritto, sempre nello stesso punto, anche con uno scorrimento
     velocissimo e anche risalendo (Luca, 08/11). Da ferma: un tocco nuovo la fa ripartire subito; uno scorrimento che
     continua (lo stesso dito, l'inerzia, la rotella) la trova ferma per mezzo secondo, e poi riparte. Se al momento del fermo
     il dito è sullo schermo del telefono, il suo movimento passa alla schermata dopo (o a quella prima). */
  var root = document.documentElement;
  var lastPy = null, armed = true, locked = false, lockStart = 0, lockY = 0, HOLD_MS = 500;      // mezzo secondo (Luca, 08/11)
  var touchOn = false, touchY = 0, touchStartY = 0, driving = false, stepped = false, pageDriving = false;
  var startOnPhone = false, decided = false, pageVel = 0, lastMoveAt = 0;
  function pageFling(v) {                          // l'inerzia della pagina dopo il dito, in punti al millisecondo
    var t0 = performance.now();
    function go(now) {
      var dt = Math.min(32, now - t0); t0 = now;
      window.scrollBy({ top: v * dt, behavior: 'instant' });
      v *= Math.pow(0.95, dt / 16);
      if (Math.abs(v) > 0.03 && !touchOn && !locked) requestAnimationFrame(go);
    }
    requestAnimationFrame(go);
  }
  function overPhone(x, y) {
    var r = view.getBoundingClientRect();
    return x >= r.left && x <= r.right && y >= r.top && y <= r.bottom;
  }
  function stopAt(now) {
    locked = true; lockStart = now; armed = false; lockY = yStop;
    root.style.overflow = 'hidden';
    window.scrollTo({ top: yStop, behavior: 'instant' });
    setTimeout(release, HOLD_MS + 20);
    return yStop;
  }
  function unlock() { locked = false; root.style.overflow = ''; }
  function release() {
    if (!locked) return;
    if (touchOn && driving) return;                 // il dito sta passando le schermate: si libera quando si stacca
    if (performance.now() - lockStart < HOLD_MS) return;
    unlock();
  }
  function goSlide(dir) {
    var i = Math.max(0, Math.min(slides.length - 1, slideNow() + dir));
    view.scrollTo({ top: i * page, behavior: 'smooth' });
  }
  // Un collegamento della pagina (il menu, «Scopri come funziona», il piede) porta alla sua sezione: il salto passa sopra al
  // telefono, e il fermo non lo deve prendere. Nel mock lo prendeva, e chi toccava «Piani» restava sul telefono (08/11). Il
  // salto è morbido (scroll-behavior: smooth, app.css) e dura quanto la strada: resta un salto finché la pagina scorre.
  var leapUntil = 0;
  function leap() { leapUntil = performance.now() + 400; if (locked) unlock(); }
  document.addEventListener('click', function (ev) {
    if (ev.target.closest && ev.target.closest('a[href^="#"]')) leap();
  }, true);
  window.addEventListener('hashchange', leap);
  // All'ultima schermata andando avanti, o alla prima tornando indietro, lo scorrimento è della pagina (Luca, 08/11).
  function atEdge(dir) { var i = slideNow(); return (dir > 0 && i >= slides.length - 1) || (dir < 0 && i <= 0); }
  window.addEventListener('touchstart', function (ev) {
    if (ev.touches.length !== 1) return;
    touchOn = true; touchY = touchStartY = ev.touches[0].clientY; stepped = false; pageDriving = false;
    startOnPhone = overPhone(ev.touches[0].clientX, ev.touches[0].clientY); decided = false; pageVel = 0;
    lastMoveAt = performance.now();
    if (locked && performance.now() - lockStart > 120) unlock();     // un tocco nuovo dopo il fermo: la pagina riparte
  }, { passive: true });
  window.addEventListener('touchmove', function (ev) {
    if (!touchOn || ev.touches.length !== 1) return;
    var x = ev.touches[0].clientX, y = ev.touches[0].clientY, step = touchY - y, now = performance.now();
    touchY = y;
    // Un gesto che comincia sullo schermo del telefono già all'ultima schermata (andando avanti) o alla prima (tornando
    // indietro) è della pagina: il dito la muove come se toccasse fuori.
    if (!decided && !locked && startOnPhone && Math.abs(touchStartY - y) > 6) {
      decided = true;
      if (atEdge(touchStartY - y > 0 ? 1 : -1)) pageDriving = true;
    }
    if (pageDriving) {
      if (ev.cancelable) ev.preventDefault();
      window.scrollBy({ top: step, behavior: 'instant' });
      var dt = Math.max(1, now - lastMoveAt);
      pageVel = 0.7 * pageVel + 0.3 * (step / dt);
      lastMoveAt = now;
      return;
    }
    lastMoveAt = now;
    if (locked && !driving && overPhone(x, y)) { driving = true; touchStartY = y; }
    if (driving) {
      if (ev.cancelable) ev.preventDefault();
      var dy = touchStartY - y;
      if (!stepped && Math.abs(dy) > 40) {
        stepped = true;
        if (atEdge(dy > 0 ? 1 : -1)) { unlock(); driving = false; pageDriving = true; armed = false; }
        else goSlide(dy > 0 ? 1 : -1);
      }
    } else if (locked && ev.cancelable) {
      ev.preventDefault();                          // durante il fermo la pagina sta ferma
    }
  }, { passive: false });
  function touchDone() {
    if (!touchOn) return;
    touchOn = false; driving = false;
    if (pageDriving && Math.abs(pageVel) > 0.1) pageFling(pageVel);
    pageDriving = false;
    if (locked) release();
  }
  window.addEventListener('touchend', touchDone, { passive: true });
  window.addEventListener('touchcancel', touchDone, { passive: true });
  // La rotella sul computer: sopra lo schermo del telefono ogni gesto passa una schermata (la rotella da sola, in un
  // carosello a pagine, tornava indietro alla schermata di prima); durante il fermo il resto della pagina sta fermo.
  // wheelAt e' l'ultimo passo di schermata (il gesto che continua non ne fa un secondo), wheelLast l'ultimo evento: la somma
  // dei piccoli scatti del trackpad si azzera solo dopo una pausa. Con un tempo solo la somma ripartiva a ogni evento, e uno
  // scorrimento lento sul telefono non passava mai la schermata (revisione del 09/11).
  var wheelAt = 0, wheelLast = 0, wheelSum = 0;
  window.addEventListener('wheel', function (ev) {
    if (!ev.deltaY) return;                         // una rotella di lato non e' un passo, e non disarma il fermo
    var on = overPhone(ev.clientX, ev.clientY);
    if (!on && !locked) return;
    var now = performance.now(), dir = ev.deltaY > 0 ? 1 : -1;
    if (!on) { ev.preventDefault(); return; }
    if (now - wheelAt <= 550) { ev.preventDefault(); wheelAt = Math.max(wheelAt, now - 300); return; }  // lo stesso gesto
    if (atEdge(dir)) {                              // un gesto in più dall'ultima (o dalla prima) schermata: la pagina
      if (locked) unlock();
      armed = false;
      return;
    }
    ev.preventDefault();
    if (now - wheelLast > 250) wheelSum = 0;
    wheelLast = now;
    wheelSum += ev.deltaY;
    if (Math.abs(wheelSum) > 30) { wheelAt = now; wheelSum = 0; goSlide(dir); }
  }, { passive: false });

  function tapped() { if (!touched) { touched = true; ask(); } }
  ['touchstart', 'pointerdown', 'wheel'].forEach(function (type) {
    view.addEventListener(type, tapped, { passive: true });
  });

  var queued = false;
  function ask() { if (!queued) { queued = true; window.requestAnimationFrame(frame); } }
  function remeasure() { measure(); ask(); }
  window.addEventListener('scroll', ask, { passive: true });
  view.addEventListener('scroll', ask, { passive: true });
  // Sull'iPhone l'altezza cambia di poco quando compare o sparisce la barra del browser: lì non si rimisura.
  window.addEventListener('resize', function () {
    if (window.innerWidth !== vw || Math.abs(window.innerHeight - vh) > 150) remeasure();
  });
  window.addEventListener('load', remeasure);
  shots.forEach(function (img) { if (!img.complete) img.addEventListener('load', remeasure); });
  if (document.fonts && document.fonts.ready) document.fonts.ready.then(remeasure);
  measure();
  ask();
})();
