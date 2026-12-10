// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
// The editing mode of a Confluence page tab: the toolbar runs the browser's editing commands, and phantomEdited()
// returns the title and the body as XHTML, with Confluence's own elements as the placeholder comments the IDE replaces.
(function () {
  var body = document.getElementById('ph-body');
  var title = document.getElementById('ph-title');
  var url = document.getElementById('ph-url');
  var range = null;
  // Enter makes paragraphs, which storage format has, not the divs Chromium makes by default
  document.execCommand('defaultParagraphSeparator', false, 'p');

  if (title) title.addEventListener('keydown', function (e) {
    if (e.key === 'Enter') { e.preventDefault(); body.focus(); }
  });

  document.getElementById('ph-tools').addEventListener('mousedown', function (e) {
    var button = e.target.closest('button');
    if (!button) return;
    // keeps the selection in the page, which a click on a button would otherwise take away
    e.preventDefault();
    var cmd = button.dataset.cmd;
    if (cmd === 'link') {
      var selection = window.getSelection();
      range = selection.rangeCount ? selection.getRangeAt(0).cloneRange() : null;
      url.hidden = false;
      url.value = '';
      setTimeout(function () { url.focus(); }, 0);
    } else if (cmd === 'table') {
      document.execCommand('insertHTML', false,
        '<table><tbody><tr><th><p><br></p></th><th><p><br></p></th></tr><tr><td><p><br></p></td><td><p><br></p></td></tr></tbody></table><p><br></p>');
    } else {
      document.execCommand(cmd, false, button.dataset.value || null);
    }
  });

  url.addEventListener('keydown', function (e) {
    if (e.key !== 'Enter' && e.key !== 'Escape') return;
    e.preventDefault();
    var href = url.value.trim();
    url.hidden = true;
    body.focus();
    if (range) {
      var selection = window.getSelection();
      selection.removeAllRanges();
      selection.addRange(range);
    }
    if (e.key === 'Enter' && href) {
      if (range && !range.collapsed) document.execCommand('createLink', false, href);
      else document.execCommand('insertHTML', false, '<a href="' + href.replace(/"/g, '&quot;') + '">' + href.replace(/</g, '&lt;') + '</a>');
    }
  });

  var RENAME = { B: 'strong', I: 'em', STRIKE: 's', DIV: 'p' };

  window.phantomEdited = function () {
    var copy = body.cloneNode(true);
    // innermost first, so a wrapper's children are already comments when it is replaced
    Array.prototype.slice.call(copy.querySelectorAll('[data-ph]')).reverse().forEach(function (el) {
      var n = el.getAttribute('data-ph');
      if (el.classList.contains('ph-wrap')) {
        el.replaceWith.apply(el, [document.createComment('phs:' + n)]
          .concat(Array.prototype.slice.call(el.childNodes), [document.createComment('phe:' + n)]));
      } else {
        el.replaceWith(document.createComment('ph:' + n));
      }
    });
    Array.prototype.slice.call(copy.querySelectorAll('*')).reverse().forEach(function (el) {
      ['style', 'class', 'id', 'contenteditable', 'dir'].forEach(function (a) { el.removeAttribute(a); });
      if (el.tagName === 'SPAN' && !el.attributes.length || el.tagName === 'FONT') {
        el.replaceWith.apply(el, Array.prototype.slice.call(el.childNodes));
      } else if (RENAME[el.tagName]) {
        var renamed = document.createElement(RENAME[el.tagName]);
        while (el.firstChild) renamed.appendChild(el.firstChild);
        el.replaceWith(renamed);
      }
    });
    var serializer = new XMLSerializer();
    var xhtml = Array.prototype.map.call(copy.childNodes, function (node) {
      return serializer.serializeToString(node);
    }).join('').replace(/ xmlns="http:\/\/www\.w3\.org\/1999\/xhtml"/g, '');
    return JSON.stringify({ title: title ? title.innerText : '', body: xhtml });
  };
})();
