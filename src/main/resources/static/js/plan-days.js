/*
 * «Che giorni puoi?» (28/12): what the answers add up to, said as they are given. Every word is on the page, written by the
 * server: this script shows the count that is true, and how many cards «Usa le mie schede» has. Without it the lines stay as the
 * server wrote them, and the answers leave all the same.
 */
(function () {
  "use strict";

  var form = document.getElementById('plan-days');
  if (!form) return;

  function ticked(name) {
    return form.querySelectorAll('input[name="' + name + '"]:checked').length;
  }

  function say() {
    var days = ticked('giorni');
    form.querySelectorAll('[data-days-said] > [data-days]').forEach(function (one) {
      one.hidden = Number(one.getAttribute('data-days')) !== days;
    });
    var said = form.querySelector('[data-cards-said]');
    if (said) {
      var n = ticked('scheda');
      said.textContent = n === 0 ? '' : n === 1 ? said.getAttribute('data-one') : said.getAttribute('data-many').replace('%N%', String(n));
    }
  }

  form.addEventListener('change', say);
  // The answers kept from before come back after this script (steps.js), and the page can return from the browser's cache.
  window.addEventListener('pageshow', say);
  document.addEventListener('DOMContentLoaded', say);
  say();
})();
