/* ---------------------------------------------------------------------------
 * The sign-up, one screen at a time (31/12, templates/auth/register.html).
 *
 * One form in one page: «Continua» checks the screen in view and shows the next, the arrow and the browser's «back» go to the one
 * before, and only «Attiva il mio account» sends. NOTHING TYPED IS KEPT, here or in the browser: there are two passwords in it.
 * Its own file and not steps.js, which keeps every answer. Loaded before app.js, so the two capture listeners below come before its
 * validation: a field that has just become right is known to be right when app.js takes its sentence away.
 * ------------------------------------------------------------------------ */
(function () {
  'use strict';

  /** The same address twice: capitals and spaces at the ends do not count, as on the server (RegistrationForm.isEmailConfirmed). */
  function sameAddress(one, other) {
    return one.trim().toLowerCase() === other.trim().toLowerCase();
  }

  /** The screen the arrow of this one goes to without a history to walk: null where it follows its link, out of the sign-up. */
  function before(steps, here, opened) {
    var first = opened === 'account' ? 'sport' : opened;
    return here === first ? null : steps[steps.indexOf(here) - 1] || null;
  }

  /** The screen after this one, or null on the last. */
  function after(steps, here) {
    return steps[steps.indexOf(here) + 1] || null;
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { sameAddress: sameAddress, before: before, after: after };
    return;
  }

  var form = document.querySelector('form[data-signup]');
  if (!form) return;

  var screens = Array.prototype.slice.call(form.querySelectorAll('[data-signup-step]'));
  var names = screens.map(function (screen) { return screen.dataset.signupStep; });
  var guides = Array.prototype.slice.call(document.querySelectorAll('[data-signup-guide]'));
  var opened = (screens.find(function (screen) { return screen.classList.contains('is-open'); }) || screens[0]).dataset.signupStep;
  var here = opened;
  /** How many screens of this page are below the one in view, in the browser's history. */
  var depth = 0;

  function screenOf(name) {
    return screens[names.indexOf(name)];
  }

  /** Shows a screen, or a guide over it; only the arrow in view is the «back» of the page, for the gesture of the iPhone. */
  function show(name, guide, quietly) {
    here = name;
    screens.forEach(function (screen) {
      var mine = !guide && screen.dataset.signupStep === name;
      screen.classList.toggle('is-open', mine);
      var arrow = screen.querySelector('[data-signup-back]');
      if (arrow) arrow.toggleAttribute('data-back', mine);
    });
    guides.forEach(function (one) {
      var mine = one.dataset.signupGuide === guide;
      one.hidden = !mine;
      one.querySelector('[data-signup-guide-back]').toggleAttribute('data-back', mine);
    });
    if (quietly) return;
    window.scrollTo(0, 0);
    var title = (guide ? guides.find(function (one) { return !one.hidden; }) : screenOf(name)).querySelector('.page-title');
    title.tabIndex = -1;
    title.focus({ preventScroll: true });
  }

  function go(name, guide) {
    depth += 1;
    window.history.pushState({ signup: name, guide: guide || null, depth: depth }, '');
    show(name, guide);
  }

  // ---------- what a field cannot say alone ----------

  var ticks = Array.prototype.slice.call(form.querySelectorAll('[data-signup-sport]'));
  var other = form.elements.otherSport;

  function judge() {
    var email = form.elements.confirmEmail;
    var password = form.elements.confirmPassword;
    email.setCustomValidity(email.value && !sameAddress(form.elements.email.value, email.value) ? form.dataset.emailDiffers : '');
    password.setCustomValidity(password.value && password.value !== form.elements.password.value ? form.dataset.passwordDiffers : '');
    var some = ticks.some(function (tick) { return tick.checked; });
    ticks[0].setCustomValidity(some ? '' : form.dataset.noSport);
    other.required = ticks.some(function (tick) { return tick.checked && tick.value === 'OTHER'; });
    [email, password, ticks[0], other].forEach(function (field) {
      if (field.getAttribute('aria-invalid') === 'true' && field.checkValidity()) settle(field);
    });
  }

  /** Takes the sentence away from a field made right by another one: app.js looks only at the field just touched. */
  function settle(field) {
    var note = document.getElementById(field.getAttribute('aria-describedby') || '');
    if (note && note.classList.contains('field-error-live')) note.remove();
    field.removeAttribute('aria-invalid');
    field.removeAttribute('aria-describedby');
  }

  ['input', 'change'].forEach(function (kind) {
    document.addEventListener(kind, function (event) {
      if (event.target.form === form) judge();
    }, true);
  });

  // ---------- forward and back ----------

  /** The fields of this screen that are not right yet; the first takes the finger. */
  function refused(screen) {
    judge();
    var wrong = Array.prototype.filter.call(screen.querySelectorAll(':invalid'), function (field) { return field.willValidate; });
    // One sentence for a group of radios, not one for each.
    wrong = wrong.filter(function (field, at) {
      return field.type !== 'radio' || wrong.findIndex(function (one) { return one.name === field.name; }) === at;
    });
    if (!wrong.length) {
      window.myonoClearInvalid(form);
      return false;
    }
    window.myonoShowEveryInvalid(form, wrong);
    wrong[0].focus();
    return true;
  }

  function next() {
    var to = after(names, here);
    if (to && !refused(screenOf(here))) go(to);
  }

  form.addEventListener('click', function (event) {
    if (event.target.closest('[data-signup-next]')) {
      next();
      return;
    }
    var eye = event.target.closest('[data-signup-eye]');
    if (eye) {
      var field = document.getElementById(eye.dataset.signupEye);
      var shown = field.type === 'password';
      field.type = shown ? 'text' : 'password';
      eye.setAttribute('aria-pressed', String(shown));
      return;
    }
    var said = event.target.closest('[data-signup-say]');
    if (said) answer(said);
  });

  document.addEventListener('click', function (event) {
    if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey) return;
    var back = event.target.closest('[data-signup-back], [data-signup-guide-back]');
    if (back) {
      var step = before(names, here, opened);
      if (depth > 0) {
        event.preventDefault();
        window.history.back();
      } else if (step) {
        event.preventDefault();
        show(step);
      }
      return;
    }
    var guide = event.target.closest('[data-signup-guide-open]');
    if (guide) {
      event.preventDefault();
      go(here, guide.dataset.signupGuideOpen);
    }
  }, true);

  window.addEventListener('popstate', function (event) {
    var state = event.state && event.state.signup ? event.state : { signup: opened, guide: null, depth: 0 };
    depth = state.depth;
    show(state.signup, state.guide);
  });

  // Enter in a field asks for the next screen; on the last one everything is looked at again, wherever it was asked.
  document.addEventListener('submit', function (event) {
    if (event.target !== form) return;
    if (after(names, here)) {
      event.preventDefault();
      event.stopImmediatePropagation();
      next();
      return;
    }
    judge();
    var wrong = form.querySelector(':invalid');
    var screen = wrong && wrong.closest('[data-signup-step]');
    if (screen && screen.dataset.signupStep !== here) go(screen.dataset.signupStep);
    if (!wrong) {
      // A password sent in clear type would be offered by the browser among the words of a text field.
      form.querySelectorAll('[data-signup-eye]').forEach(function (eye) {
        document.getElementById(eye.dataset.signupEye).type = 'password';
        eye.setAttribute('aria-pressed', 'false');
      });
    }
  }, true);

  // ---------- the promise, tried ----------

  /** «Applica» puts the photo away and shows the week before and after; «Lascia com'è» only answers. */
  function answer(button) {
    var demo = button.closest('[data-signup-demo]');
    button.parentNode.hidden = true;
    if (button.dataset.signupSay === 'yes') {
      demo.querySelector('[data-signup-week]').hidden = false;
      form.querySelector('.signup-photo').classList.add('is-away');
    }
    demo.querySelector('[data-signup-said]').textContent = button.dataset.said;
  }

  form.classList.add('is-stepped');
  form.querySelectorAll('[data-signup-eye]').forEach(function (eye) { eye.hidden = false; });
  // A page left and found again by the browser may start with the screen it was left on.
  var left = window.history.state && window.history.state.signup ? window.history.state : null;
  if (left && names.indexOf(left.signup) >= 0 && opened !== 'account') {
    depth = left.depth;
    // The passwords are gone with the page: past the account there is nothing to continue from.
    show(names.indexOf(left.signup) > names.indexOf('account') ? 'account' : left.signup, null, true);
  } else {
    show(opened, null, true);
  }
  judge();
})();
