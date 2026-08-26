/*
 * Daily check-in interactions.
 *
 * The server owns every invariant. This module only improves speed: opens the native bottom sheet,
 * counts completed metrics, reveals controlled DOMS areas and gives immediate tap/save feedback.
 * It carries no translated copy; visible strings arrive through data attributes from Thymeleaf.
 */
(function () {
  'use strict';

  function openDialog(dialog) {
    if (typeof dialog.showModal === 'function') {
      if (!dialog.open) {
        dialog.showModal();
      }
    } else {
      dialog.setAttribute('open', '');
    }
  }

  function closeDialog(dialog) {
    if (typeof dialog.close === 'function') {
      dialog.close();
    } else {
      dialog.removeAttribute('open');
    }
  }

  function initialise(card) {
    var dialog = card.querySelector('[data-checkin-dialog]');
    var form = card.querySelector('[data-checkin-form]');
    if (!dialog || !form) {
      return;
    }

    var metrics = Array.prototype.slice.call(form.querySelectorAll('[data-checkin-metric]'));
    var submit = form.querySelector('[data-checkin-submit]');
    var progress = form.querySelector('.checkin-progress');
    var progressCount = form.querySelector('[data-checkin-progress-count]');
    var progressBars = progress
      ? Array.prototype.slice.call(progress.querySelectorAll('.checkin-progress-bars span'))
      : [];
    var domsAreas = form.querySelector('[data-checkin-doms-areas]');

    function selectedDoms() {
      return form.querySelector('[data-checkin-doms-level]:checked');
    }

    function syncDomsAreas() {
      if (!domsAreas) {
        return;
      }
      var selected = selectedDoms();
      var show = selected && Number(selected.value) > 1;
      domsAreas.hidden = !show;
      if (!show) {
        domsAreas.querySelectorAll('input[type="checkbox"]').forEach(function (input) {
          input.checked = false;
        });
      }
    }

    function syncCompletion() {
      var complete = metrics.filter(function (metric) {
        return Boolean(metric.querySelector('input[type="radio"]:checked'));
      }).length;

      if (submit) {
        submit.disabled = complete !== metrics.length;
      }
      if (progress) {
        progress.setAttribute('aria-valuenow', String(complete));
      }
      if (progressCount) {
        progressCount.textContent = complete + '/' + metrics.length;
      }
      progressBars.forEach(function (bar, index) {
        bar.classList.toggle('is-complete', index < complete);
      });
    }

    card.querySelectorAll('[data-checkin-open]').forEach(function (button) {
      button.addEventListener('click', function () {
        openDialog(dialog);
      });
    });

    card.querySelectorAll('[data-checkin-close]').forEach(function (button) {
      button.addEventListener('click', function () {
        closeDialog(dialog);
      });
    });

    form.addEventListener('change', function (event) {
      if (event.target && event.target.matches('input[type="radio"]')) {
        var face = event.target.nextElementSibling;
        if (face) {
          face.classList.remove('is-touched');
          // Restart a deliberately short tap animation even when correcting an answer.
          void face.offsetWidth;
          face.classList.add('is-touched');
        }
      }
      syncDomsAreas();
      syncCompletion();
    });

    form.addEventListener('submit', function (event) {
      syncCompletion();
      if (!submit || submit.disabled) {
        event.preventDefault();
        return;
      }
      submit.classList.add('is-saving');
      submit.setAttribute('aria-busy', 'true');
      var label = submit.querySelector('[data-checkin-save-label]');
      if (label && submit.dataset.savingLabel) {
        label.textContent = submit.dataset.savingLabel;
      }
    });

    syncDomsAreas();
    syncCompletion();

    if (dialog.dataset.openOnError === 'true') {
      openDialog(dialog);
    }
  }

  function start() {
    document.querySelectorAll('[data-checkin-card]').forEach(initialise);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', start);
  } else {
    start();
  }
})();
