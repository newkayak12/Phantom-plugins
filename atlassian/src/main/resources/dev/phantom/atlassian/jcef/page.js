// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
// Expands open and close on a click of their title, as on the site; they start closed, as Confluence shows them.
document.addEventListener('click', function (e) {
  var control = e.target.closest && e.target.closest('.expand-control');
  if (!control) return;
  control.parentElement.classList.toggle('open');
  e.preventDefault();
});
