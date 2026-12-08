package openmsme.gstr9.domain;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import openmsme.gstr9.domain.Difference.Severity;

/**
 * Ties the year together: the month-by-month GSTR-1 against GSTR-3B and
 * GSTR-2B against GSTR-3B comparisons, the internal checks of GSTR-9, the three
 * GSTR-9C reconciliations, and whether GSTR-9 and GSTR-9C apply at all.
 */
public final class Reconciler {

    /** GSTR-1 outward figures against GSTR-3B 3.1(a)+(b) for one month. */
    public record MonthRow(YearMonth month, Amount gstr1, Amount gstr3b, Amount diff, boolean hasGstr1, boolean hasGstr3b) {
    }

    /** GSTR-2B ITC against GSTR-3B 4(A)(5) for one month. */
    public record ItcRow(YearMonth month, Amount gstr2b, Amount gstr3b, Amount diff) {
    }

    public record Applicability(long aggregateTurnover, boolean fromReturn, boolean gstr9Mandatory, boolean gstr9cRequired,
                                LocalDate dueDate, String summary) {
    }

    public record Result(Sheet gstr9, Sheet gstr9c, List<MonthRow> outward, List<ItcRow> itc, List<Difference> differences,
                         Applicability applicability) {

        public long count(Severity s) {
            return differences.stream().filter(d -> d.severity() == s).count();
        }
    }

    private Reconciler() {
    }

    public static Result run(Workbook w) {
        Sheet g9 = Gstr9.compute(w);
        Sheet g9c = Gstr9c.compute(w, g9);
        List<MonthRow> outward = outward(w);
        List<ItcRow> itc = itc(w);
        Applicability app = applicability(w, g9);
        List<Difference> diffs = new ArrayList<>();
        long tol = w.tolerance();

        coverage(w, diffs);
        for (MonthRow m : outward) {
            if ((m.hasGstr1() || m.hasGstr3b()) && !m.diff().within(tol)) {
                boolean over = m.diff().tax() > 0;
                diffs.add(new Difference(over ? Severity.ACTION : Severity.EXPLAIN, "1 vs 3B " + m.month(),
                        "GSTR-1 and GSTR-3B differ for " + monthName(m.month()), m.diff(), Line.Kind.SUPPLY,
                        m.diff().tax() > 0
                                ? "GSTR-1 declares more tax than GSTR-3B 3.1(a)+(b) for the month. Unless a later month's GSTR-3B made it good, this is tax short-paid: pay it with interest (FORM GST DRC-03) or correct GSTR-1 in a later return."
                                : m.diff().tax() < 0
                                        ? "GSTR-3B carries more tax than GSTR-1 for the month: an invoice missing from GSTR-1, a later amendment, or excess payment. Find the invoices behind it."
                                        : "Tax agrees but the values differ: check zero-rated, credit-note and amendment values between the two returns."));
            }
        }
        Amount out1 = Amount.sum(outward.stream().map(MonthRow::gstr1).toList());
        Amount out3b = Amount.sum(outward.stream().map(MonthRow::gstr3b).toList());
        if (!out1.minus(out3b).within(tol)) {
            diffs.add(new Difference(out1.minus(out3b).tax() > 0 ? Severity.ACTION : Severity.EXPLAIN, "1 vs 3B year",
                    "GSTR-1 and GSTR-3B differ for the year as a whole", out1.minus(out3b), Line.Kind.SUPPLY,
                    "The monthly differences above do not net off over the year. GSTR-9 table 4 comes from GSTR-1 while table 9 comes from GSTR-3B, so this gap shows up between them."));
        }

        gstr9Checks(w, g9, diffs, tol);
        gstr9cChecks(w, g9c, app, diffs, tol);

        for (ItcRow r : itc) {
            if (!r.diff().within(tol) && r.diff().tax() < 0 && !r.gstr2b().isZero()) {
                diffs.add(new Difference(Severity.CHECK, "2B vs 3B " + r.month(), "More ITC availed than GSTR-2B shows for " + monthName(r.month()),
                        r.diff(), Line.Kind.TAX, "GSTR-3B 4(A)(5) is above GSTR-2B for the month. It can be timing (ITC of an earlier month availed now); the year-level check is table 8D."));
            }
        }
        diffs.sort(Comparator.comparing(Difference::severity));
        return new Result(g9, g9c, outward, itc, diffs, app);
    }

    // ---------- the month-wise comparisons ----------

    static Amount gstr1Outward(Workbook w, YearMonth m) {
        Amount t = Amount.ZERO;
        for (Line l : new Line[] {Line.B2C, Line.B2B, Line.EXP_WPAY, Line.SEZ_WPAY, Line.DEEMED, Line.ADV, Line.DN, Line.AMD_PLUS,
                Line.EXP_WOPAY, Line.SEZ_WOPAY}) {
            t = t.plus(w.get(l, m));
        }
        return t.minus(w.get(Line.CN, m)).minus(w.get(Line.AMD_MINUS, m));
    }

    static List<MonthRow> outward(Workbook w) {
        List<MonthRow> out = new ArrayList<>();
        for (YearMonth m : w.months()) {
            Amount a = gstr1Outward(w, m);
            Amount b = w.get(Line.T31A, m).plus(w.get(Line.T31B, m));
            out.add(new MonthRow(m, a, b, a.minus(b), w.hasMonth(Line.Form.GSTR1, m), w.hasMonth(Line.Form.GSTR3B, m)));
        }
        return out;
    }

    static List<ItcRow> itc(Workbook w) {
        List<ItcRow> out = new ArrayList<>();
        for (YearMonth m : w.months()) {
            Amount a = w.get(Line.ITC_2B, m);
            Amount b = w.get(Line.T4A5, m);
            out.add(new ItcRow(m, a, b, a.minus(b)));
        }
        return out;
    }

    private static void coverage(Workbook w, List<Difference> diffs) {
        for (Line.Form f : new Line.Form[] {Line.Form.GSTR1, Line.Form.GSTR3B, Line.Form.GSTR2B}) {
            if (!w.hasForm(f)) {
                diffs.add(new Difference(f == Line.Form.GSTR2B ? Severity.CHECK : Severity.ACTION, f.label(),
                        "No " + f.label() + " figures imported", Amount.ZERO, Line.Kind.VALUE,
                        f == Line.Form.GSTR2B ? "Table 8A (ITC as per GSTR-2B) will read zero, so table 8D will show all ITC as unsupported."
                                : "The tables that come from " + f.label() + " will read zero."));
                continue;
            }
            List<String> missing = new ArrayList<>();
            for (YearMonth m : w.months()) {
                if (!w.hasMonth(f, m)) {
                    missing.add(m.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + m.getYear());
                }
            }
            if (!missing.isEmpty()) {
                diffs.add(new Difference(Severity.CHECK, f.label(), "No " + f.label() + " figures for " + missing.size() + " month(s)",
                        Amount.ZERO, Line.Kind.VALUE, String.join(", ", missing)
                                + ". Fine if those were nil returns or you file quarterly (enter the quarter in its last month); otherwise import them."));
            }
        }
    }

    private static void gstr9Checks(Workbook w, Sheet g9, List<Difference> diffs, long tol) {
        if (negative(g9.get("6B-I"))) {
            diffs.add(new Difference(Severity.ACTION, "6B", "ITC break-up exceeds the 6B total", g9.get("6B-I"), Line.Kind.TAX,
                    "Capital goods plus input services entered for 6B are more than GSTR-3B 4(A)(5) less reclaimed ITC, so 'inputs' comes out negative. Recheck the break-up."));
        }
        if (negative(g9.get("6D"))) {
            diffs.add(new Difference(Severity.ACTION, "6C/6D", "Reverse-charge ITC from unregistered persons exceeds 3B 4(A)(3)", g9.get("6D"), Line.Kind.TAX,
                    "6C is part of GSTR-3B 4(A)(3); it cannot be more than the whole."));
        }
        if (negative(w.total(Line.T4A5).minus(w.input(Input.ITC_RECLAIMED)))) {
            diffs.add(new Difference(Severity.ACTION, "6H", "Reclaimed ITC exceeds GSTR-3B 4(A)(5)", w.input(Input.ITC_RECLAIMED), Line.Kind.TAX,
                    "Reclaimed ITC is reported inside 4(A)(5) of GSTR-3B, so it cannot exceed it."));
        }
        Amount rev3b = w.total(Line.T4B1).plus(w.total(Line.T4B2));
        Amount rev9 = g9.get("7I");
        if (!rev9.minus(rev3b).within(tol)) {
            diffs.add(new Difference(Severity.EXPLAIN, "7I", "Reversals by reason do not add up to GSTR-3B 4(B)", rev9.minus(rev3b), Line.Kind.TAX,
                    "Table 7 (reversals split by rule) totals differently from GSTR-3B 4(B)(1)+4(B)(2) for the year ("
                            + Money.format(rev9.tax()) + " against " + Money.format(rev3b.tax()) + " in tax). Split every 3B reversal into 7A–7H, or explain the gap."));
        }
        Amount d8 = g9.get("8D");
        if (d8.tax() < -tol) {
            diffs.add(new Difference(Severity.ACTION, "8D", "ITC availed exceeds GSTR-2B", d8, Line.Kind.TAX,
                    "6B+6H (plus 8C) is more than the ITC GSTR-2B shows. Under section 16(2)(aa) of the CGST Act, ITC is restricted to invoices the supplier has furnished; find the unsupported invoices and reverse what is not supported."));
        } else if (d8.tax() > tol) {
            Amount unexplained = d8.minus(g9.get("8E")).minus(g9.get("8F"));
            if (!unexplained.within(tol)) {
                diffs.add(new Difference(Severity.EXPLAIN, "8D", "GSTR-2B shows ITC you did not avail", d8, Line.Kind.TAX,
                        "The gap is " + Money.format(unexplained.tax()) + " in tax after 8E (not availed) and 8F (ineligible). ITC not availed in time lapses; account for the rest in 8C, 8E or 8F."));
            }
        }
        Amount i8 = g9.get("8I");
        if (!i8.within(tol)) {
            diffs.add(new Difference(i8.tax() < 0 ? Severity.ACTION : Severity.EXPLAIN, "8I", "IGST on imports paid and availed differ", i8, Line.Kind.TAX,
                    i8.tax() < 0 ? "More IGST on imports availed (6E) than paid on bills of entry (8G). Check the bills of entry."
                            : "IGST paid on imports (8G) exceeds what was availed (6E): enter what is still available in 8J, or it lapses."));
        }
        Amount payable = g9.get("9-PAYABLE");
        Amount paid = g9.get("9-CASH").plus(g9.get("9-ITC"));
        if (!payable.minus(paid).within(tol)) {
            diffs.add(new Difference(payable.minus(paid).tax() > 0 ? Severity.ACTION : Severity.CHECK, "9", "Tax payable and tax paid differ",
                    payable.minus(paid), Line.Kind.TAX,
                    payable.minus(paid).tax() > 0 ? "GSTR-3B shows tax payable that was not paid in cash or through ITC. Pay the balance (with interest) before filing."
                            : "More paid than payable, head by head. Check for a head-wise mismatch or excess payment."));
        }
        Amount liability = g9.get("4N").taxOnly();
        if (!liability.minus(payable).within(tol) && w.hasForm(Line.Form.GSTR3B)) {
            diffs.add(new Difference(liability.minus(payable).tax() > 0 ? Severity.ACTION : Severity.EXPLAIN, "4N vs 9",
                    "Tax on supplies (4N) and tax payable (table 9) differ", liability.minus(payable), Line.Kind.TAX,
                    liability.minus(payable).tax() > 0
                            ? "Tax on GSTR-1 supplies plus reverse charge (4N) is above the tax payable declared in GSTR-3B. Additional liability found while preparing GSTR-9 is paid through FORM GST DRC-03."
                            : "GSTR-3B declared more tax payable than the supplies in 4N carry — often a GSTR-1 omission or an amendment made in the next year's returns."));
        }
        for (String ref : new String[] {"4N", "6A"}) {
            Amount a = g9.get(ref);
            if (Math.abs(a.cgst() - a.sgst()) > tol) {
                diffs.add(new Difference(Severity.CHECK, ref, "CGST and SGST are unequal in " + ref,
                        Amount.ofTax(0, a.cgst() - a.sgst(), 0, 0), Line.Kind.TAX,
                        "Intra-state tax splits equally between CGST and SGST/UTGST, so the two columns normally match. A difference shown in the CGST column here is CGST minus SGST: look for a typing slip."));
            }
        }
    }

    private static void gstr9cChecks(Workbook w, Sheet g9c, Applicability app, List<Difference> diffs, long tol) {
        boolean noTb = w.trialBalance().isEmpty();
        if (noTb) {
            diffs.add(new Difference(app.gstr9cRequired() ? Severity.ACTION : Severity.CHECK, "9C", "No trial balance imported", Amount.ZERO, Line.Kind.VALUE,
                    "GSTR-9C tables 5 and 12 start from the books; without a trial balance they compare the return against zero."));
            return;
        }
        if (w.tbImbalance() != 0) {
            diffs.add(new Difference(Severity.CHECK, "TB", "The trial balance does not balance", Amount.ofValue(w.tbImbalance()), Line.Kind.VALUE,
                    "Debits minus credits is " + Money.format(w.tbImbalance()) + ". A partial extract is fine if it holds every turnover and input-tax account; otherwise re-export it."));
        }
        if (w.tbTotal(TbAccount.Role.TURNOVER) == 0) {
            diffs.add(new Difference(Severity.ACTION, "5A", "No trial-balance account is marked as turnover", Amount.ZERO, Line.Kind.VALUE,
                    "Mark the sales / revenue-from-operations accounts with the TURNOVER role."));
        }
        Amount r5 = g9c.get("5R");
        if (!r5.within(tol)) {
            diffs.add(new Difference(r5.value() < 0 ? Severity.ACTION : Severity.EXPLAIN, "9C 5R", "Un-reconciled gross turnover", r5, Line.Kind.VALUE,
                    r5.value() < 0 ? "Books turnover (after adjustments) is higher than the turnover in the annual return: supplies may be missing from the returns. Explain each reason in table 6 of GSTR-9C; tax on any supply not declared is additional liability (table 11, paid through DRC-03)."
                            : "The annual return declares more turnover than the books after adjustments. Explain each reason in table 6 of GSTR-9C (for example a supply booked in the next year, or an adjustment not yet entered in 5B–5O)."));
        }
        Amount g7 = g9c.get("7G");
        if (!g7.within(tol)) {
            diffs.add(new Difference(g7.value() < 0 ? Severity.ACTION : Severity.EXPLAIN, "9C 7G", "Un-reconciled taxable turnover", g7, Line.Kind.VALUE,
                    (g7.value() < 0 ? "Taxable turnover per the books is above what tax was declared on in the annual return. "
                            : "The annual return declares tax on more turnover than the books show as taxable. ")
                            + "Explain each reason in table 8 of GSTR-9C. Credit and debit notes on non-taxable supplies (GSTR-9 5H–5K) also show up here."));
        }
        Amount f12 = g9c.get("12F");
        if (!f12.within(tol)) {
            diffs.add(new Difference(f12.tax() > 0 ? Severity.ACTION : Severity.EXPLAIN, "9C 12F", "Un-reconciled input tax credit", f12, Line.Kind.TAX,
                    f12.tax() > 0 ? "The annual return claims more net ITC (7J) than the books carry. Explain in table 13 of GSTR-9C; ITC claimed without support in the books is liable to be reversed (table 16)."
                            : "The books carry more ITC than the annual return claims: credit not availed, booked to the wrong year, or blocked. Explain in table 13 of GSTR-9C."));
        }
    }

    // ---------- applicability ----------

    static Applicability applicability(Workbook w, Sheet g9) {
        boolean fromReturn = w.aggregateTurnover() < 0;
        long agg = fromReturn ? g9.get("5N").value() : w.aggregateTurnover();
        boolean nine = agg > w.gstr9Threshold();
        boolean nineC = agg > w.gstr9cThreshold();
        String basis = fromReturn ? "this GSTIN's turnover in GSTR-9 5N" : "the aggregate turnover you entered";
        String summary = "Aggregate turnover " + Money.format(agg) + " (" + basis + "). "
                + (nine ? "Above the GSTR-9 threshold of " + Money.format(w.gstr9Threshold()) + ": the annual return is to be filed."
                        : "Not above " + Money.format(w.gstr9Threshold()) + ": GSTR-9 has been optional for such taxpayers by notification — check the notification for this year.")
                + " " + (nineC ? "Above " + Money.format(w.gstr9cThreshold()) + ": a self-certified GSTR-9C is to be filed with it."
                        : "Not above " + Money.format(w.gstr9cThreshold()) + ": GSTR-9C is not required at the default threshold.")
                + " Thresholds are set by notification each year — check current rules.";
        return new Applicability(agg, fromReturn, nine, nineC, w.fy().statutoryDueDate(), summary);
    }

    private static boolean negative(Amount a) {
        return a.igst() < 0 || a.cgst() < 0 || a.sgst() < 0 || a.cess() < 0 || a.value() < 0;
    }

    private static String monthName(YearMonth m) {
        return m.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + m.getYear();
    }
}
