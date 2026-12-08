# GSTR-9/9C Annual Reconciliation Prep

A free, local tool that takes a year of **GSTR-1, GSTR-3B and GSTR-2B** figures plus your **trial balance**, auto-populates the **GSTR-9** tables, runs the **GSTR-9C** turnover and ITC reconciliations, and lists every difference you have to fix or explain before filing.

Part of [Open MSME](https://sreenivas-sadhu-prabhakara.github.io/openmsme/) — open-source tools for micro and small businesses in India and the Philippines. Explainer: <https://sreenivas-sadhu-prabhakara.github.io/gstr-9-9c-annual-reconciliation-prep/>

## What it does

The annual return means tying twelve months of returns to the books, by hand, in a spreadsheet nobody can audit. This tool does that part:

- **Ingests the year** from two plain CSV files: one row per form, month and return line (`form,month,line,value,igst,cgst,sgst,cess`), and a trial balance (`account,debit,credit[,role]`). A file with any bad row is refused whole, with every error listed, so a half-imported year never happens. Re-importing the same file is safe — it replaces those month-and-line figures and leaves the rest alone.
- **Populates GSTR-9**: Part II tables 4 and 5 (outward supplies, with sub-totals and 5N total turnover), Part III tables 6, 7 and 8 (ITC availed, reversed, and the GSTR-2B comparison), Part IV table 9 (tax paid). Every row shows where its figure came from — "GSTR-1 B2B", "GSTR-3B 4(A)(5)", "6B+6H", or "your figure" for the break-ups only you can supply.
- **Reconciles for GSTR-9C** (Part A): table 5 gross turnover from the audited books to the annual return with all the 5B–5O adjustments, table 7 taxable turnover, table 12 net ITC. Books figures come from the trial-balance accounts you mark as turnover or input tax.
- **Lists the differences**, each with the amount, the GST-head break-up and what to do about it, ranked: **ACTION** (likely wrong or short-paid — fix or pay before filing), **EXPLAIN** (a genuine difference, to explain in table 6, 8 or 13 of GSTR-9C), **CHECK** (worth a look, often fine). It compares GSTR-1 against GSTR-3B month by month and for the year, GSTR-2B against GSTR-3B month by month, runs GSTR-9's own internal checks (6J, 8D, 8I, table 9 payable vs paid, 4N vs table 9, CGST≠SGST typing slips), flags missing months, and checks that the trial balance balances.
- **Says whether the forms apply at all**, from the aggregate turnover on the PAN (or this GSTIN's 5N if you leave it blank), against thresholds you can edit.
- **Exports** the whole thing — GSTR-9, GSTR-9C, the month-wise comparisons and the difference list — as one CSV, and prints cleanly.

Everything stays in one JSON file on your machine. No account, no upload, no outbound network call of any kind.

## Who it's for

Businesses above the annual-return thresholds and the CAs who prepare their GSTR-9 and GSTR-9C — typically a firm with one accountant, a tally of monthly returns, and a trial balance.

## The named rules it implements

| Rule | Source | How it is used |
| --- | --- | --- |
| Annual return by every registered person for the financial year | **CGST Act, section 44** | The tool prepares GSTR-9; the due date it shows is 31 December following the end of the year, which is the date in section 44 — **extensions are granted by notification, so check the date for your year** |
| Self-certified reconciliation statement with the annual return above the notified turnover | **CGST Act, section 44 (as amended by the Finance Act 2021)**; the form is **GSTR-9C** | The 9C sheet (Part A tables 5, 7 and 12) |
| Form GSTR-9 and Form GSTR-9C layouts, as notified | **CGST Rules, rule 80** | Row references (4A–4N, 5A–5N, 6A–6O, 7A–7J, 8A–8K, table 9; 9C 5A–5R, 7A–7G, 12A–12F) |
| ITC restricted to invoices furnished by the supplier | **CGST Act, section 16(2)(aa)** | Named in the table 8D difference when ITC availed exceeds GSTR-2B |
| Blocked credits | **CGST Act, section 17(5)** | GSTR-9 row 7E |
| Reversals by reason | **CGST Rules, rules 37, 39, 42, 43** | GSTR-9 rows 7A–7D |
| Value of supply | **CGST Act, section 15** | GSTR-9C row 5M |
| Deemed supply | **CGST Act, Schedule I** | GSTR-9C row 5D |
| Additional liability found while preparing the annual return is paid through **FORM GST DRC-03** | CGST Rules | Named in the difference text, not computed |

**Thresholds and the due date are parameters, not constants.** The defaults — ₹2 crore for GSTR-9 and ₹5 crore for GSTR-9C — are the ones in force at the time of writing; both are set by notification and have changed. They sit in the workbook form labelled "check current rules". The tool states no rate: tax figures come from the returns you import.

## Install and run

Java 21+ and Maven. No runtime dependencies — the JDK's built-in `com.sun.net.httpserver` only; JUnit 5 is test scope.

```sh
mvn -q package
java -jar target/gstr-9-9c-annual-reconciliation-prep.jar
# options
java -jar target/gstr-9-9c-annual-reconciliation-prep.jar -addr 127.0.0.1:9000 -data ~/gstr9.json
# tests
mvn -q test
```

Open <http://127.0.0.1:8080/> and click **Load the worked example** to see a full year with the usual gaps planted in it. **Download the sample CSV** from the import panel for the exact column layout.

| Flag | Default | Meaning |
| --- | --- | --- |
| `-addr` | `127.0.0.1:8080` | Address to listen on (loopback only by default). |
| `-data` | `./gstr-9-9c-annual-reconciliation-prep-data.json` | The local data file. |

Data lives in that one JSON file, written atomically with owner-only permissions; a refused change is rolled back. Back it up by copying the file.

Money is held as **whole paise in a `long`** — never a binary float. Amounts parse with Indian or Western digit grouping, a leading minus or accounting brackets, and at most two decimals; a third decimal is refused rather than silently rounded.

Layout: `src/main/java/openmsme/gstr9/domain` (pure logic, no I/O) · `src/main/java/openmsme/gstr9/app` (JSON, file store, HTTP server) · `src/main/resources/web` (UI) · `docs/` (GitHub Pages explainer).

## Scope and accuracy

- A **preparation aid, not a filing tool and not professional advice**. It does not connect to the GST portal, does not generate the JSON the portal accepts, and files nothing.
- It works on **totals per month per return line** that you export from your accounting software or read off the filed returns. It does not read invoices, GSTR-2A/2B JSON, or portal downloads, and it does not match invoice by invoice.
- **One GSTIN per workbook.** GSTR-9 is filed GSTIN-wise, and that is how the tool works; aggregate turnover across the PAN is a figure you enter, for the applicability check only.
- **Rate-wise tables are not covered**: GSTR-9 tables 10–14 (particulars of the next year's transactions), 15–18 (demands, refunds, HSN summary, late fee), and the transition-credit rows 6K, 6L, which concern only the first years of GST. GSTR-9C Part A tables 6, 8, 9, 10, 11, 13, 14, 15 and 16 (the reasons, the rate-wise tax liability and the auditor's recommendation) are where you write the explanations this tool hands you — it does not write them for you.
- Only the normal taxpayer's annual return is covered. The composition taxpayer's annual return (**GSTR-9A**) and the e-commerce operator's statement (**GSTR-9B**) are not.
- **Quarterly filers (QRMP)**: enter the quarter's figures in its last month.
- It knows only the figures you import. A return filed wrongly, or an account given the wrong role in the trial balance, stays wrong — the tool will show you a difference, not the truth.
- Thresholds, due dates and form layouts change by notification. **Confirm against the current forms and instructions on the GST portal before filing.**

MIT licensed.
