/* ---------------------------------------------------------------------------
 * A page that waits for Myono keeps asking until the answer is there (29/12).
 *
 * Reported from an Android phone, writing a plan: «era rimasto bloccato a 71, ho dovuto fare swipe per far ricaricare la pagina». Each
 * of these waits is a chain - the reply carries the next question (`.plan-create-poll`, hx-trigger="load") - and one question
 * without an answer ends it: the phone changes network, or the app goes behind another one and its request is dropped. The plan
 * was ready on the server three minutes before somebody reloaded.
 *
 * So the last question is watched, whatever stopped it: still on the page after ASK_AGAIN_MS, it is asked again; and at once when
 * the athlete comes back to the app. One rule for every wait of the class.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  /** The questions leave every one or two seconds and the server answers at once: a question this old was lost. */
  var ASK_AGAIN_MS = 10000;
  /** Coming back to the app: a question older than this did not survive the way out. */
  var BACK_MS = 3000;
  var LOOK_MS = 1000;

  /** Whether a question that has been on the page for `age` is asked again. */
  function isLost(age, visible, justBack) {
    return visible && age >= (justBack ? BACK_MS : ASK_AGAIN_MS);
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { isLost: isLost };
    return;
  }

  var question = null;
  var since = 0;

  function look(justBack) {
    var found = document.querySelector('.plan-create-poll[hx-get]');
    if (found !== question) {
      question = found;
      since = Date.now();
    }
    if (!question || !window.htmx || !isLost(Date.now() - since, !document.hidden, justBack === true)) return;
    since = Date.now();
    // The old one may still be open, and htmx would keep the new one in line behind it.
    window.htmx.trigger(question, 'htmx:abort');
    window.htmx.ajax('GET', question.getAttribute('hx-get'), { source: question, target: question, swap: 'outerHTML' });
  }

  window.setInterval(look, LOOK_MS);
  document.addEventListener('visibilitychange', function () { look(true); });
  window.addEventListener('online', function () { look(true); });
})();
