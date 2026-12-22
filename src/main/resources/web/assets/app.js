/* GSTR-9/9C Prep — the local interface.
 *
 * Every rule and every sum lives in the Java domain behind /api; this file only
 * draws the answers. All text goes in with textContent, never as markup. */
(function () {
  "use strict";

  var meta = null;   // /api/state: roles, line codes, workbooks
  var wb = null;     // the open workbook view

  function el(tag, cls, text) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text !== undefined && text !== null) n.textContent = String(text);
    return n;
  }
  function byId(id) { return document.getElementById(id); }
  function clear(n) { while (n.firstChild) n.removeChild(n.firstChild); }
  function cell(c, cls, header) {
    var td = el(header ? "th" : "td", cls || "");
    if (c instanceof Node) td.appendChild(c); else td.textContent = c == null ? "" : String(c);
    return td;
  }
  function row(cells, header, classes) {
    var tr = el("tr");
    cells.forEach(function (c, i) { tr.appendChild(cell(c, classes ? classes[i] : "", header)); });
    return tr;
  }
  function chip(text, colour) { return el("span", "chip " + colour, text); }
  function button(text, onClick) { var b = el("button", "", text); b.type = "button"; b.addEventListener("click", onClick); return b; }
  function neg(s) { return typeof s === "string" && s.charAt(0) === "-"; }
  function num(s) { return s === "0.00" ? "–" : s; }
  function monthLabel(ym) {
    var names = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
    var p = ym.split("-");
    return names[Number(p[1]) - 1] + " " + p[0];
  }

  function flash(msg, level) {
    var box = byId("flash");
    box.textContent = msg || "";
    if (level) box.setAttribute("data-level", level); else box.removeAttribute("data-level");
    box.hidden = !msg;
  }

  function api(method, path, body) {
    var opts = { method: method, headers: {} };
    if (body !== undefined) { opts.headers["Content-Type"] = "application/json"; opts.body = JSON.stringify(body); }
    return fetch(path, opts).then(function (r) {
      return r.json().then(function (j) {
        if (!r.ok) { var e = new Error(j && j.error ? j.error : "the tool returned " + r.status); e.errors = j && j.errors; throw e; }
        return j;
      });
    });
  }
  function fail(e) { flash(e.message, "bad"); }
  function q(params) {
    return "?" + Object.keys(params).map(function (k) { return encodeURIComponent(k) + "=" + encodeURIComponent(params[k]); }).join("&");
  }

  /** Copies the column headings onto the cells: on a phone each row is stacked and shows them (app.css). */
  function stack(t) {
    var heads = Array.prototype.map.call(t.rows[0].cells, function (c) { return c.textContent; });
    t.classList.add("stack");
    Array.prototype.forEach.call(t.rows, function (tr) {
      Array.prototype.forEach.call(tr.cells, function (c, i) { c.setAttribute("data-label", heads[i] || ""); });
    });
  }

  /* ---------- workbook list ---------- */

  function loadState() {
    return api("GET", "/api/state").then(function (s) {
      meta = s;
      byId("data-file").textContent = s.dataFile;
      drawList();
      drawLineCodes();
    });
  }

  function drawList() {
    var t = byId("workbooks");
    clear(t);
    if (!meta.workbooks.length) {
      t.appendChild(row(["No workbooks yet. Start one for a GSTIN and year, or load the worked example."]));
      return;
    }
    t.appendChild(row(["GSTIN", "Legal name", "Year", "Status", ""], true));
    meta.workbooks.forEach(function (w) {
      var status = w.action ? chip(w.action + " to fix", "red") : w.explain ? chip(w.explain + " to explain", "amber") : chip("reconciled", "green");
      var tr = row([w.gstin, w.legalName, w.fy, status, button("Open", function () { openWorkbook(w.id); })]);
      if (wb && wb.id === w.id) tr.className = "sel";
      t.appendChild(tr);
    });
  }

  function drawLineCodes() {
    var t = byId("line-codes");
    if (t.rows.length) return;
    t.appendChild(row(["Form", "Line code", "What it is", "Columns"], true));
    meta.lines.forEach(function (l) {
      var cols = l.kind === "SUPPLY" ? "value + tax" : l.kind === "VALUE" ? "value only" : "tax only";
      t.appendChild(row([l.form, l.code, l.label, cols], false, ["", "ref", "", ""]));
    });
  }

  /* ---------- header and settings ---------- */

  var FIELDS = ["gstin", "legalName", "fy", "tolerance", "gstr9Threshold", "gstr9cThreshold", "aggregateTurnover"];

  function showHeader(w) {
    byId("header-panel").hidden = false;
    byId("header-title").textContent = w ? "Workbook " + w.id + " — " + w.gstin + " " + w.fy : "New workbook";
    byId("delete-workbook").hidden = !w;
    Array.prototype.forEach.call(document.querySelectorAll(".field.settings"), function (f) { f.hidden = !w; });
    FIELDS.forEach(function (f) {
      var v = "";
      if (w) v = f in w ? w[f] : w.settings[f];
      byId("h-" + f).value = v == null ? "" : v;
    });
  }

  function headerBody() {
    var b = {};
    FIELDS.forEach(function (f) { b[f] = byId("h-" + f).value; });
    return b;
  }

  byId("new-workbook").addEventListener("click", function () {
    wb = null;
    byId("workbook-panel").hidden = true;
    showHeader(null);
    drawList();
    byId("h-gstin").focus();
  });

  byId("load-sample").addEventListener("click", function () {
    api("POST", "/api/sample").then(function (v) {
      flash("Worked example loaded: a made-up firm with the usual gaps planted in it.", "ok"); show(v); return loadState();
    }).catch(fail);
  });

  byId("header-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var req = wb ? api("PUT", "/api/workbook" + q({ id: wb.id }), headerBody()) : api("POST", "/api/workbook", headerBody());
    req.then(function (v) { flash("Workbook saved.", "ok"); show(v); return loadState(); }).catch(fail);
  });

  byId("delete-workbook").addEventListener("click", function () {
    if (!wb || !window.confirm("Delete workbook " + wb.gstin + " " + wb.fy + " and everything imported into it?")) return;
    api("DELETE", "/api/workbook" + q({ id: wb.id })).then(function () {
      wb = null;
      byId("workbook-panel").hidden = true; byId("header-panel").hidden = true;
      flash("Workbook deleted.", "ok");
      return loadState();
    }).catch(fail);
  });

  /* ---------- one workbook ---------- */

  function openWorkbook(id) {
    api("GET", "/api/workbook" + q({ id: id })).then(function (v) { flash(""); show(v); drawList(); }).catch(fail);
  }

  function show(v) {
    wb = v;
    showHeader(v);
    byId("workbook-panel").hidden = false;
    drawVerdict(); drawDifferences(); drawImported(); drawOutward(); drawItc(); drawInputs(); drawTb();
    byId("layout-note").textContent = "Form layout in use from FY " + v.layout.since + " (" + v.layout.source + "). " + v.layout.note;
    drawSheet(byId("gstr9"), v.gstr9); drawSheet(byId("gstr9c"), v.gstr9c);
    byId("export-csv").href = "/api/export.csv" + q({ id: v.id });
  }

  function update(promise, message) {
    return promise.then(function (v) { flash(message, "ok"); show(v); return loadState(); }).catch(fail);
  }

  function drawVerdict() {
    var box = byId("verdict"), c = wb.counts;
    clear(box);
    box.className = "result-primary " + (c.ACTION ? "verdict-bad" : "verdict-ok");
    box.appendChild(el("div", "k", wb.gstin + " · " + (wb.legalName || "—") + " · FY " + wb.fy));
    box.appendChild(el("div", "v", c.ACTION ? c.ACTION + " to fix before filing" : c.EXPLAIN ? "Nothing to fix · " + c.EXPLAIN + " to explain" : "Reconciled"));
    box.appendChild(el("div", "sub", c.ACTION + " action · " + c.EXPLAIN + " explain · " + c.CHECK + " check. " + wb.applicability.summary));
    box.appendChild(el("div", "sub", "Statutory due date under section 44: " + wb.applicability.dueDate + " (extensions are notified separately)."));
  }

  function amountText(a, columns) {
    if (columns === "VALUE") return "value " + a.value;
    var parts = [];
    if (columns === "SUPPLY") parts.push("value " + a.value);
    ["igst", "cgst", "sgst", "cess"].forEach(function (h) { if (a[h] !== "0.00") parts.push(h.toUpperCase() + " " + a[h]); });
    return parts.join(" · ");
  }

  function drawDifferences() {
    var ul = byId("differences");
    clear(ul);
    if (!wb.differences.length) { ul.appendChild(el("li", "", "No differences: the returns, the books and the tables agree.")); return; }
    var label = { ACTION: "action", EXPLAIN: "explain", CHECK: "check" };
    wb.differences.forEach(function (d) {
      var li = el("li", d.severity);
      li.appendChild(el("strong", "sev", label[d.severity]));
      li.appendChild(el("span", "ref", d.ref));
      li.appendChild(el("span", "", d.title));
      if (!d.amount.zero) li.appendChild(el("span", "amt", amountText(d.amount, d.columns)));
      li.appendChild(el("span", "why", d.detail));
      ul.appendChild(li);
    });
  }

  function drawImported() {
    var i = wb.imported;
    byId("imported").textContent = "Months with figures: GSTR-1 " + i.GSTR1 + "/12 · GSTR-3B " + i.GSTR3B + "/12 · GSTR-2B " + i.GSTR2B +
      "/12 · trial balance " + wb.trialBalance.length + " accounts.";
  }

  function drawOutward() {
    var t = byId("outward");
    clear(t);
    t.appendChild(row(["Month", "GSTR-1 value", "GSTR-1 tax", "3B value", "3B tax", "Diff value", "Diff tax", ""], true, ["", "n", "n", "n", "n", "n", "n", ""]));
    wb.outward.forEach(function (m) {
      var none = !m.hasGstr1 && !m.hasGstr3b;
      var status = none ? chip("no data", "grey") : m.ok ? chip("agrees", "green") : chip("differs", Number(m.diff.tax.replace(/,/g, "")) > 0 ? "red" : "amber");
      var tr = row([monthLabel(m.month), num(m.gstr1.value), num(m.gstr1.tax), num(m.gstr3b.value), num(m.gstr3b.tax), num(m.diff.value), num(m.diff.tax), status],
        false, ["", "n", "n", "n", "n", "n" + (neg(m.diff.value) ? " neg" : ""), "n" + (neg(m.diff.tax) ? " neg" : ""), ""]);
      if (none) tr.className = "missing";
      t.appendChild(tr);
    });
    stack(t);
  }

  function drawItc() {
    var t = byId("itc");
    clear(t);
    t.appendChild(row(["Month", "GSTR-2B ITC", "3B 4(A)(5) ITC", "Difference", ""], true, ["", "n", "n", "n", ""]));
    wb.itc.forEach(function (m) {
      var none = m.gstr2b.zero && m.gstr3b.zero;
      var status = none ? chip("no data", "grey") : m.ok ? chip("agrees", "green") : chip(neg(m.diff.tax) ? "3B above 2B" : "2B above 3B", neg(m.diff.tax) ? "amber" : "grey");
      var tr = row([monthLabel(m.month), num(m.gstr2b.tax), num(m.gstr3b.tax), num(m.diff.tax), status], false, ["", "n", "n", "n" + (neg(m.diff.tax) ? " neg" : ""), ""]);
      if (none) tr.className = "missing";
      t.appendChild(tr);
    });
    stack(t);
  }

  /* ---------- year inputs ---------- */

  var HEADS = ["igst", "cgst", "sgst", "cess"];
  var HEAD_NAMES = { igst: "IGST", cgst: "CGST", sgst: "SGST/UTGST", cess: "Cess" };

  function drawInputs() {
    var box = byId("inputs");
    clear(box);
    [["9", "GSTR-9 — ITC break-ups, reversals and table 8"], ["9C", "GSTR-9C — books to return"]].forEach(function (g) {
      var group = el("div", "inputs-group");
      group.appendChild(el("h3", "", g[1]));
      var head = el("div", "inrow head");
      ["Row", ""].concat(HEADS.map(function (f) { return HEAD_NAMES[f]; })).forEach(function (h) { head.appendChild(el("span", "", h)); });
      var shownHead = false;
      wb.inputs.filter(function (i) { return i.form === g[0]; }).forEach(function (i) {
        if (i.shape === "TAX" && !shownHead) { group.appendChild(head); shownHead = true; }
        var r = el("div", "inrow" + (i.shape === "VALUE" ? " value" : ""));
        r.appendChild(el("span", "ref", i.ref));
        var lbl = el("label", "lbl", i.label);
        r.appendChild(lbl);
        var fields = i.shape === "VALUE" ? ["value"] : HEADS;
        fields.forEach(function (f) {
          var inp = el("input");
          inp.type = "text"; inp.inputMode = "decimal"; inp.autocomplete = "off";
          inp.id = "in-" + i.code + "-" + f;
          inp.setAttribute("data-code", i.code); inp.setAttribute("data-field", f);
          inp.setAttribute("aria-label", i.ref + " " + i.label + " " + (f === "value" ? "amount" : f.toUpperCase()));
          inp.value = i.amount[f] === "0.00" ? "" : i.amount[f];
          if (f === fields[0]) lbl.htmlFor = inp.id;
          var box1 = el("span", "box", null);
          if (f !== "value") { var h = el("span", "boxhead", HEAD_NAMES[f]); h.setAttribute("aria-hidden", "true"); box1.appendChild(h); }
          box1.appendChild(inp);
          r.appendChild(box1);
        });
        group.appendChild(r);
      });
      box.appendChild(group);
    });
  }

  byId("inputs-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var body = {};
    Array.prototype.forEach.call(document.querySelectorAll("#inputs input[data-code]"), function (inp) {
      var c = inp.getAttribute("data-code");
      body[c] = body[c] || {};
      body[c][inp.getAttribute("data-field")] = inp.value;
    });
    update(api("PUT", "/api/inputs" + q({ id: wb.id }), body), "Year inputs saved.");
  });

  /* ---------- trial balance ---------- */

  function drawTb() {
    var t = byId("tb");
    clear(t);
    if (!wb.trialBalance.length) { t.appendChild(row(["No trial balance imported yet."])); return; }
    t.appendChild(row(["Account", "Debit", "Credit", "Role", "Read as"], true, ["", "n", "n", "", "n"]));
    wb.trialBalance.forEach(function (a) {
      var sel = el("select");
      sel.setAttribute("aria-label", "Role of " + a.name);
      meta.roles.forEach(function (r) { var o = el("option", "", r.label); o.value = r.code; sel.appendChild(o); });
      sel.value = a.role;
      sel.addEventListener("change", function () {
        update(api("PUT", "/api/role" + q({ id: wb.id }), { account: a.name, role: sel.value }), "Role of " + a.name + " changed.");
      });
      t.appendChild(row([a.name, a.debit, a.credit, sel, a.role === "NONE" ? "–" : a.balance], false, ["", "n", "n", "", "n"]));
    });
    if (wb.tbImbalance !== "0.00") t.appendChild(row(["Debit − credit (does not balance)", "", "", "", wb.tbImbalance], false, ["", "n", "n", "", "n neg"]));
    stack(t);
  }

  /* ---------- computed forms ---------- */

  function drawSheet(box, sheet) {
    clear(box);
    sheet.tables.forEach(function (tb) {
      var wrap = el("div", "sheet-table");
      wrap.appendChild(el("h3", "", "Table " + tb.number + " — " + tb.heading));
      var tw = el("div", "tablewrap"), t = el("table", "board num");
      t.appendChild(row(["Row", "Description", "Value", "IGST", "CGST", "SGST/UTGST", "Cess", "From"], true, ["", "", "n", "n", "n", "n", "n", ""]));
      tb.rows.forEach(function (r) {
        var v = r.columns === "TAX" ? "" : num(r.value);
        var tax = r.columns === "VALUE" ? ["", "", "", ""] : [num(r.igst), num(r.cgst), num(r.sgst), num(r.cess)];
        var vals = [v].concat(tax);
        var cls = ["ref", ""].concat(vals.map(function (x) { return "n" + (neg(x) ? " neg" : ""); })).concat(["src"]);
        var tr = row([r.ref, r.label].concat(vals).concat([r.source]), false, cls);
        if (r.total) tr.className = "total";
        t.appendChild(tr);
      });
      stack(t); tw.tabIndex = 0;
      tw.appendChild(t); wrap.appendChild(tw); box.appendChild(wrap);
    });
  }

  /* ---------- import ---------- */

  var FORMATS = {
    returns: "Columns: form, month, line, value, igst, cgst, sgst, cess. One row per return line per month; rows for the same line and month are added. Re-importing replaces those months' figures.",
    tb: "Columns: account, debit, credit, role (optional). Replaces the whole trial balance."
  };
  function describeKind() { byId("i-format").textContent = FORMATS[byId("i-kind").value]; }
  byId("i-kind").addEventListener("change", describeKind);
  describeKind();

  byId("i-file").addEventListener("change", function () {
    var f = byId("i-file").files[0];
    if (!f) return;
    if (f.size > 8 * 1024 * 1024) { flash("That file is over 8 MB; split it by form.", "bad"); return; }
    var r = new FileReader();
    r.onload = function () { byId("i-csv").value = String(r.result); };
    r.onerror = function () { flash("Could not read " + f.name + ".", "bad"); };
    r.readAsText(f);
  });

  byId("import-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var errs = byId("import-errors");
    clear(errs);
    var csv = byId("i-csv").value;
    if (!csv.trim()) { flash("Choose or paste a CSV first.", "bad"); return; }
    api("POST", "/api/import" + q({ id: wb.id }), { kind: byId("i-kind").value, csv: csv }).then(function (res) {
      flash("Imported " + res.rows + " rows into " + res.cells + (byId("i-kind").value === "tb" ? " accounts." : " month-and-line figures."), "ok");
      byId("i-csv").value = ""; byId("i-file").value = "";
      show(res.view);
      return loadState();
    }).catch(function (e) {
      fail(e);
      (e.errors || []).forEach(function (m) { errs.appendChild(el("li", "bad", m)); });
    });
  });

  Array.prototype.forEach.call(document.querySelectorAll("[data-clear]"), function (b) {
    b.addEventListener("click", function () {
      var form = b.getAttribute("data-clear");
      if (!window.confirm("Remove every imported " + b.textContent.replace("Clear ", "") + " figure from this workbook?")) return;
      update(api("DELETE", "/api/entries" + q({ id: wb.id, form: form })), b.textContent.replace("Clear", "Cleared") + ".");
    });
  });
  byId("clear-tb").addEventListener("click", function () {
    if (!window.confirm("Remove the trial balance from this workbook?")) return;
    update(api("DELETE", "/api/tb" + q({ id: wb.id })), "Trial balance cleared.");
  });
  byId("print").addEventListener("click", function () { window.print(); });

  loadState().catch(fail);
})();
