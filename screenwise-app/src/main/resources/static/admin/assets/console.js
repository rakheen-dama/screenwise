// Screenwise admin console. No inline scripts; loaded with defer.
(function () {
  "use strict";

  // Every htmx request carries the CSRF token Spring Security put in the page's meta tags.
  document.addEventListener("htmx:configRequest", function (event) {
    var token = document.querySelector('meta[name="_csrf"]');
    var header = document.querySelector('meta[name="_csrf_header"]');
    if (token && header) {
      event.detail.headers[header.content] = token.content;
    }
  });

  // Severe text is blurred until clicked; the click reveals that one item only.
  document.addEventListener("click", function (event) {
    var target = event.target instanceof Element ? event.target.closest(".severe") : null;
    if (target) {
      target.classList.add("revealed");
    }
  });
})();
