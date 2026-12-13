/*
 * «Condividi il profilo» (13/12): the phone's share sheet with the profile link where the browser has one, otherwise the link
 * copied and the button saying so. The Android WebView has no navigator.share, so the copy is the way there.
 */
(function () {
  "use strict";

  /** Says on the button, for two seconds, that the link was copied. */
  function said(button) {
    var word = button.textContent;
    button.textContent = button.getAttribute("data-share-done") || word;
    setTimeout(function () { button.textContent = word; }, 2000);
  }

  /** Copies the link, with the old way where the clipboard API is not there. */
  function copy(button, url) {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(url).then(function () { said(button); }, function () { oldCopy(button, url); });
      return;
    }
    oldCopy(button, url);
  }

  function oldCopy(button, url) {
    var field = document.createElement("textarea");
    field.value = url;
    field.setAttribute("readonly", "");
    field.style.position = "fixed";
    field.style.opacity = "0";
    document.body.appendChild(field);
    field.select();
    try {
      document.execCommand("copy");
      said(button);
    } catch (ignored) {
      window.prompt("", url);
    }
    field.remove();
  }

  document.addEventListener("click", function (event) {
    var button = event.target.closest("[data-share-profile]");
    if (!button) {
      return;
    }
    var url = location.origin + button.getAttribute("data-share-path");
    if (typeof navigator.share === "function") {
      navigator.share({ title: button.getAttribute("data-share-title") || "", url: url }).catch(function (error) {
        if (!error || error.name !== "AbortError") {
          copy(button, url);
        }
      });
      return;
    }
    copy(button, url);
  });
})();
