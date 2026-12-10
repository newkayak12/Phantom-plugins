// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
// The editing mode of a Jira issue tab: phantomAdf() returns the title and the edited body as an ADF document, with the
// nodes the IDE kept as {"type":"ph","n":N} placeholders it puts back.
(function () {
  var MARKS = { STRONG: 'strong', B: 'strong', EM: 'em', I: 'em', U: 'underline', S: 'strike', STRIKE: 'strike', DEL: 'strike', CODE: 'code' };
  var BLOCKS = /^(P|DIV|H[1-6]|UL|OL|BLOCKQUOTE|PRE|TABLE|HR)$/;

  function placeholder(el) { return el.nodeType === 1 && el.hasAttribute('data-ph'); }

  function inline(node, marks, out) {
    if (node.nodeType === 3) {
      if (node.data) out.push(marks.length ? { type: 'text', text: node.data, marks: marks } : { type: 'text', text: node.data });
      return;
    }
    if (node.nodeType !== 1) return;
    if (placeholder(node)) { out.push({ type: 'ph', n: +node.getAttribute('data-ph') }); return; }
    if (node.tagName === 'BR') { out.push({ type: 'hardBreak' }); return; }
    var next = marks;
    var mark = MARKS[node.tagName];
    if (mark) next = marks.concat([{ type: mark }]);
    if (node.tagName === 'A' && node.getAttribute('href')) next = marks.concat([{ type: 'link', attrs: { href: node.getAttribute('href') } }]);
    node.childNodes.forEach(function (c) { inline(c, next, out); });
  }

  function cells(row) {
    return Array.prototype.filter.call(row.children, function (c) { return c.tagName === 'TD' || c.tagName === 'TH'; }).map(function (c) {
      return { type: c.tagName === 'TH' ? 'tableHeader' : 'tableCell', content: nonEmpty(blocks(c)) };
    });
  }

  function nonEmpty(content) { return content.length ? content : [{ type: 'paragraph' }]; }

  function block(el) {
    var tag = el.tagName;
    if (/^H[1-6]$/.test(tag)) return { type: 'heading', attrs: { level: +tag[1] }, content: inlines(el) };
    if (tag === 'P' || tag === 'DIV') return paragraph(inlines(el));
    if (tag === 'HR') return { type: 'rule' };
    if (tag === 'PRE') return { type: 'codeBlock', content: el.innerText ? [{ type: 'text', text: el.innerText }] : [] };
    if (tag === 'BLOCKQUOTE') return { type: 'blockquote', content: nonEmpty(blocks(el)) };
    if (tag === 'UL' || tag === 'OL') {
      var items = Array.prototype.filter.call(el.children, function (c) { return c.tagName === 'LI'; })
        .map(function (li) { return { type: 'listItem', content: nonEmpty(blocks(li)) }; });
      return items.length ? { type: tag === 'UL' ? 'bulletList' : 'orderedList', content: items } : null;
    }
    var rows = Array.prototype.slice.call(el.querySelectorAll('tr')).filter(function (r) { return r.closest('table') === el; })
      .map(function (r) { return { type: 'tableRow', content: cells(r) }; });
    return rows.length ? { type: 'table', content: rows } : null;
  }

  function inlines(el) { var out = []; el.childNodes.forEach(function (c) { inline(c, [], out); }); return out; }

  function paragraph(content) { return content.length ? { type: 'paragraph', content: content } : { type: 'paragraph' }; }

  // the children of a container as blocks; loose text and inline elements between blocks become paragraphs
  function blocks(container) {
    var out = [];
    var loose = [];
    function flush() {
      var meaningful = loose.some(function (n) { return n.type !== 'text' || n.text.trim(); });
      if (meaningful) out.push(paragraph(loose));
      loose = [];
    }
    container.childNodes.forEach(function (c) {
      if (c.nodeType === 1 && placeholder(c) && c.parentElement === container && !loose.length && container.id === 'ph-body') {
        out.push({ type: 'ph', n: +c.getAttribute('data-ph') });
      } else if (c.nodeType === 1 && BLOCKS.test(c.tagName)) {
        flush();
        var b = block(c);
        if (b) out.push(b);
      } else {
        inline(c, [], loose);
      }
    });
    flush();
    return out;
  }

  window.phantomAdf = function () {
    var title = document.getElementById('ph-title');
    var doc = { type: 'doc', version: 1, content: blocks(document.getElementById('ph-body')) };
    return JSON.stringify({ title: title ? title.innerText : '', body: doc });
  };
})();
