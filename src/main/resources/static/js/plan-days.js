/*
 * «Che giorni puoi?» (28/12): what the days add up to, said as they are ticked. Every word is on the page, written by the server:
 * this script shows the count that is true. Without it the line stays as the server wrote it, and the days leave all the same.
 */
(function () {
  "use strict";

  var form = document.getElementById('plan-days');
  if (!form) return;

  function say() {
    var days = form.querySelectorAll('input[name="giorni"]:checked').length;
    document.querySelectorAll('[data-days-said] > [data-days]').forEach(function (one) {
      one.hidden = Number(one.getAttribute('data-days')) !== days;
    });
  }

  form.addEventListener('change', say);
  // The answers kept from before come back after this script (steps.js), and the page can return from the browser's cache.
  window.addEventListener('pageshow', say);
  document.addEventListener('DOMContentLoaded', say);
  say();
})();
