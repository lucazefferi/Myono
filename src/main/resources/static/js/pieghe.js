/* A fold opens from anywhere on its face, not only from its V (Luca, 10/12). A tap on the padding of a <details>, or on an
 * element with data-fold-face="<toggle selector>" (data-fold-body when the toggle is not a <summary>), clicks the toggle;
 * a control on the face stays its own, and an open fold closes only from the band above its content.
 * Pure rules, tried in mobile/tests/pieghe.test.mjs. */
(function (root) {
  "use strict";

  var CONTROLS = ['A', 'BUTTON', 'INPUT', 'SELECT', 'TEXTAREA', 'LABEL', 'SUMMARY', 'FORM', 'DIALOG', 'OPTION'];

  /** Whether a tap on this element belongs to the element itself. */
  function isControl(node) {
    return CONTROLS.indexOf(String(node.tagName).toUpperCase()) >= 0 || node.hasAttribute('data-row-grip') || node.hasAttribute('data-sheet-open')
        || node.getAttribute('role') === 'button' || node.isContentEditable === true;
  }

  /** The top of the first piece of content shown under the head, or Infinity with none. */
  function bodyTop(parts) {
    var top = Infinity;
    parts.forEach(function (part) {
      var box = part.getBoundingClientRect();
      if (box.width > 0 || box.height > 0) top = Math.min(top, box.top);
    });
    return top;
  }

  /** The content of an open <details>: its children but the summary. */
  function detailsBody(details) {
    return Array.prototype.filter.call(details.children, function (child) { return child.tagName !== 'SUMMARY'; });
  }

  function inside(node, parts) {
    return parts.some(function (part) { return part === node || part.contains(node); });
  }

  /** What a tap on a fold's face clicks: the toggle when closed, and when open only above the content. */
  function decide(toggle, open, body, target, y) {
    if (!toggle) return null;
    if (!open) return toggle;
    if (inside(target, body)) return null;
    return y < bodyTop(body) ? toggle : null;
  }

  /** The control a tap clicks for the fold, or null when the tap is not on a fold's face. */
  function foldToggle(target, y) {
    if (!target || !target.tagName) return null;
    if (target.tagName === 'DETAILS') {
      if (target.classList.contains('explain')) return null;
      var own = Array.prototype.find.call(target.children, function (child) { return child.tagName === 'SUMMARY'; });
      return decide(own, target.open, detailsBody(target), target, y);
    }
    for (var node = target; node; node = node.parentElement) {
      if (isControl(node)) return null;
      if (node.hasAttribute('data-fold-face')) return faceToggle(node, target, y);
    }
    return null;
  }

  /** The face's toggle; the content is data-fold-body where it says, else the children of the toggle's <details>. */
  function faceToggle(face, target, y) {
    var selector = face.getAttribute('data-fold-face');
    var toggle = selector ? face.querySelector(selector) : null;
    if (!toggle) return null;
    var bodySelector = face.getAttribute('data-fold-body');
    var isSummary = toggle.tagName === 'SUMMARY';
    var body = bodySelector ? Array.prototype.slice.call(face.querySelectorAll(bodySelector))
        : (isSummary ? detailsBody(toggle.parentElement) : []);
    var open = isSummary ? toggle.parentElement.open : toggle.getAttribute('aria-expanded') === 'true';
    return decide(toggle, open, body, target, y);
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { foldToggle: foldToggle };
    return;
  }

  root.document.addEventListener('click', function (event) {
    if (event.defaultPrevented || !(event.target instanceof root.Element)) return;
    if (root.getSelection && String(root.getSelection())) return;
    var toggle = foldToggle(event.target, event.clientY);
    if (toggle) toggle.click();
  });
})(typeof window === 'undefined' ? globalThis : window);
