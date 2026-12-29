/*
 * «Quando e dove?» (29/12): the race's card at the top says what is being written under it - the day and how far it is, the
 * name, the place. Every word is on the page, written by the server. A day chosen and «Fra 3 mesi» are one answer: the last one
 * touched, and the other goes.
 */
(function () {
  "use strict";

  var form = document.getElementById('race-date');
  var card = form && form.querySelector('[data-race-preview]');
  if (!card) return;
  var day = form.querySelector('input[name="giorno"]');
  var onADay = form.querySelector('input[name="fra"][value="giorno"]');
  var unset = form.querySelector('[data-race-unset]');
  var months = said('months').split(' ');
  var title = card.querySelectorAll('.next-planned-title > span');
  var what = title[title.length - 1].textContent;

  function said(word) { return card.getAttribute('data-' + word); }

  function put(where, text) {
    var piece = card.querySelector(where);
    piece.textContent = text;
    piece.hidden = !text;
  }

  function dateOf(iso) {
    var parts = /^(\d{4})-(\d\d)-(\d\d)$/.exec(iso || '');
    return parts ? { day: Number(parts[3]), month: Number(parts[2]), at: Date.UTC(parts[1], parts[2] - 1, parts[3]) } : null;
  }

  function say() {
    var picked = form.querySelector('input[name="fra"]:checked');
    var on = dateOf(picked && picked !== onADay ? picked.getAttribute('data-day') : day.value);
    var ahead = on ? Math.round((on.at - dateOf(said('today')).at) / 864e5) : 0;
    put('.race-card-day b', on ? String(on.day) : '?');
    put('.race-card-day span', on ? months[on.month - 1] : '');
    put('.next-planned-when', ahead === 1 ? said('tomorrow') : ahead > 1 ? said('ahead').replace('%N%', String(ahead)) : '');
    var name = form.querySelector('input[name="nome"]').value.trim() || said('unnamed');
    put('.race-card-name', name === what ? '' : name);
    put('.race-card-place', form.querySelector('input[name="luogo"]').value.trim());
    // An empty date is a blank box on an iPhone, and «gg/mm/aaaa» elsewhere: the page says it with its own words.
    day.classList.toggle('is-unset', !day.value);
    unset.hidden = !!day.value;
  }

  function answer(event) {
    if (event.target === day && day.value) onADay.checked = true;
    if (event.target.name === 'fra' && event.target !== onADay) day.value = '';
    say();
  }

  form.addEventListener('input', answer);
  form.addEventListener('change', answer);
  // The answers kept from before come back after this script (steps.js), and the page can return from the browser's cache.
  window.addEventListener('pageshow', say);
  document.addEventListener('DOMContentLoaded', say);
  say();
})();
