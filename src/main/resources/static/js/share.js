/*
 * Sharing with the phone's share sheet where the browser has one, otherwise copied and said (the Android WebView has no
 * navigator.share, so the copy is the way there). Two kinds: «Condividi il profilo» (13/12), a link
 * (data-share-profile, data-share-path), and a schedule of the schedules' list (27/12), its words written by the server
 * (data-share-text, data-share-words). The script writes no word of its own: «Copiato» is the button's data-share-done.
 */
(function () {
  "use strict";

  /*
   * Says, for two seconds, that it was copied: in the button's own status line when it has one (a button that is only an
   * icon would lose its icon), otherwise as the button's word.
   */
  function said(button) {
    var done = button.getAttribute("data-share-done");
    var line = button.parentElement && button.parentElement.querySelector("[data-share-said]");
    if (line) {
      line.textContent = done || "";
      line.hidden = false;
      setTimeout(function () { line.hidden = true; }, 2000);
      return;
    }
    var word = button.textContent;
    button.textContent = done || word;
    setTimeout(function () { button.textContent = word; }, 2000);
  }

  /** Copies the text, with the old way where the clipboard API is not there. */
  function copy(button, text) {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(function () { said(button); }, function () { oldCopy(button, text); });
      return;
    }
    oldCopy(button, text);
  }

  function oldCopy(button, text) {
    var field = document.createElement("textarea");
    field.value = text;
    field.setAttribute("readonly", "");
    field.style.position = "fixed";
    field.style.opacity = "0";
    document.body.appendChild(field);
    field.select();
    try {
      document.execCommand("copy");
      said(button);
    } catch (ignored) {
      window.prompt("", text);
    }
    field.remove();
  }

  /** The share sheet with what the button carries, or the copy when there is none or it fails (not when it is closed). */
  function share(button, data, text) {
    if (typeof navigator.share === "function") {
      navigator.share(data).catch(function (error) {
        if (!error || error.name !== "AbortError") {
          copy(button, text);
        }
      });
      return;
    }
    copy(button, text);
  }

  document.addEventListener("click", function (event) {
    var profile = event.target.closest("[data-share-profile]");
    if (profile) {
      var url = location.origin + profile.getAttribute("data-share-path");
      share(profile, { title: profile.getAttribute("data-share-title") || "", url: url }, url);
      return;
    }
    var schedule = event.target.closest("[data-share-text]");
    if (schedule) {
      var words = schedule.getAttribute("data-share-words") || "";
      share(schedule, { text: words }, words);
    }
  });
})();
