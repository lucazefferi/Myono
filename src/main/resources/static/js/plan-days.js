/*
 * «Che giorni puoi?» (28/12): what the answers add up to, said as they are given. Every word is on the page, written by the
 * server: this script shows the count that is true, the sports ticked in «Cosa alleni?» and how many cards «Usa le mie schede»
 * has. Without it the lines stay as the server wrote them, and the answers leave all the same.
 */
(function () {
  "use strict";

  var form = document.getElementById('plan-days');
  if (!form) return;

  function ticked(name) {
    return Array.prototype.slice.call(form.querySelectorAll('input[name="' + name + '"]:checked'));
  }

  /** What a tile is called: its own words, or the name typed for a sport the app does not have. */
  function named(input) {
    var typed = form.querySelector('input[name="altro"]');
    if (input.value === 'OTHER' && typed && typed.value.trim()) return typed.value.trim();
    var name = input.closest('.plan-tile').querySelector('.plan-tile-name');
    return name ? name.textContent.trim() : '';
  }

  function say() {
    var days = ticked('giorni').length;
    form.querySelectorAll('[data-days-said] > [data-days]').forEach(function (one) {
      one.hidden = Number(one.getAttribute('data-days')) !== days;
    });

    var line = form.querySelector('[data-sports-said]');
    var sports = ticked('sport');
    if (line && form.querySelector('input[name="sport"]')) {
      // With nothing ticked the plan trains the sports of the profile: the server reads it that way too.
      line.textContent = sports.length ? sports.map(named).join(line.getAttribute('data-and')) : line.getAttribute('data-mine');
    }

    var cards = form.querySelector('[data-cards-line]');
    if (cards) {
      var n = ticked('scheda').length;
      var said = cards.querySelector('[data-cards-said]');
      said.textContent = n === 0 ? '' : n === 1 ? said.getAttribute('data-one')
        : said.getAttribute('data-many').replace('%N%', String(n));
      // Without the gym among the sports there is no session for a card; with nothing ticked they are the profile's.
      cards.hidden = sports.length ? !sports.some(function (one) { return one.value === 'STRENGTH'; }) : !cards.hasAttribute('data-lifts');
    }
  }

  // «Vai» on the keyboard closes the sheet: it sent the form from inside it, with the days still to choose.
  form.addEventListener('keydown', function (event) {
    if (event.key !== 'Enter' || !event.target.matches('input[name="altro"]')) return;
    event.preventDefault();
    event.target.closest('dialog').querySelector('.btn[data-sheet-close]').click();
  });

  form.addEventListener('change', say);
  form.addEventListener('input', say);
  // The answers kept from before come back after this script (steps.js), and the page can return from the browser's cache.
  window.addEventListener('pageshow', say);
  document.addEventListener('DOMContentLoaded', say);
  say();
})();
