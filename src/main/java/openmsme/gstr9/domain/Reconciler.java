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

        savedUnderOldLayout(w, diffs);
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

    /** Year inputs whose meaning, or the row they belong in, changed with the FY 2024-25 form. */
    private static final Input[] REREAD = {Input.ITC_RECLAIMED, Input.ITC_OTHER, Input.REV_RULE37, Input.REV_OTHER, Input.ITC_NEXT_FY,
            Input.IGST_IMPORTS_PAID, Input.IMPORT_NOT_AVAILED, Input.ITC_EARLIER_FY};

    private static void savedUnderOldLayout(Workbook w, List<Difference> diffs) {
        if (w.inputsReviewed() || !w.layout().has(FormLayout.CURRENT_YEAR_ITC) || (w.entries().isEmpty() && w.inputs().isEmpty())) {
            return;
        }
        List<String> saved = new ArrayList<>();
        for (Input in : REREAD) {
            if (!w.input(in).isZero()) {
                saved.add(in.ref() + " " + Money.format(w.input(in).tax()));
            }
        }
        diffs.add(new Difference(Severity.ACTION, "Form", "This workbook was filled in for the form used up to FY 2023-24", Amount.ZERO, Line.Kind.VALUE,
                "From FY 2024-25 the form has new rows (" + w.layout().source() + "). Your saved figures are unchanged, but 8B no longer counts 6H, "
                        + "and last year's credit must be taken out of 6B and 7J through the new row 6A1. "
                        + (saved.isEmpty() ? "" : "Look again at the figures you saved in " + String.join(", ", saved) + ": some may belong in 6A1, 7A1, 7A2 or 8H1. ")
                        + "Go to Year inputs, correct what needs it and press Save year inputs. This line then goes."));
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
        boolean split = w.layout().has(FormLayout.CURRENT_YEAR_ITC);
        if (negative(g9.get("6B-I"))) {
            diffs.add(new Difference(Severity.ACTION, "6B", "ITC break-up exceeds the 6B total", g9.get("6B-I"), Line.Kind.TAX,
                    "Capital goods plus input services entered for 6B are more than GSTR-3B 4(A)(5) less reclaimed ITC" + (split ? " and last year's ITC (6A1)" : "") + ", so 'inputs' comes out negative. Recheck the break-up."));
        }
        if (negative(g9.get("6D"))) {
            diffs.add(new Difference(Severity.ACTION, "6C/6D", "Reverse-charge ITC from unregistered persons exceeds 3B 4(A)(3)", g9.get("6D"), Line.Kind.TAX,
                    "6C is part of GSTR-3B 4(A)(3); it cannot be more than the whole."));
        }
        if (negative(w.total(Line.T4A5).minus(w.input(Input.ITC_RECLAIMED)))) {
            diffs.add(new Difference(Severity.ACTION, "6H", "Reclaimed ITC exceeds GSTR-3B 4(A)(5)", w.input(Input.ITC_RECLAIMED), Line.Kind.TAX,
                    "Reclaimed ITC is reported inside 4(A)(5) of GSTR-3B, so it cannot exceed it."));
        }
        if (split && !negative(w.total(Line.T4A5).minus(w.input(Input.ITC_RECLAIMED))) && negative(g9.get("6B"))) {
            diffs.add(new Difference(Severity.ACTION, "6A1", "Last year's ITC plus reclaimed ITC exceeds GSTR-3B 4(A)(5)", g9.get("6B"), Line.Kind.TAX,
                    "The part of 6A1 taken through 4(A)(5) and the reclaims in 6H are both inside GSTR-3B 4(A)(5), so together they cannot exceed it. Check that no reclaim is entered in both."));
        }
        if (split && negative(g9.get("6E"))) {
            diffs.add(new Difference(Severity.ACTION, "6A1", "Last year's import credit exceeds GSTR-3B 4(A)(1)", g9.get("6E"), Line.Kind.TAX,
                    "The import part of 6A1 is inside GSTR-3B 4(A)(1); it cannot be more than the whole."));
        }
        // Without this line a new workbook reads as clean while last year's credit sits in 6B, 7J and 8B.
        if (split && w.inputsReviewed() && g9.get("6A1").isZero() && !(w.total(Line.T4A5).isZero() && w.total(Line.T4A1).isZero())) {
            FinancialYear last = new FinancialYear(w.fy().startYear() - 1);
            diffs.add(new Difference(Severity.CHECK, "6A1", "No credit of last year (FY " + last + ") is entered", Amount.ZERO, Line.Kind.TAX,
                    "Credit on FY " + last + " invoices taken in this year's GSTR-3B, usually April to October, belongs in 6A1. With nothing entered, all of 4(A)(5) and 4(A)(1) counts as this year's credit in 6B, 6E, 7J and 8B. "
                            + "If you took any, enter it in Year inputs. If you took none, nothing is missing."));
        }
        Amount rev3b = w.total(Line.T4B1).plus(w.total(Line.T4B2));
        Amount rev9 = g9.get("7I");
        if (!rev9.minus(rev3b).within(tol)) {
            diffs.add(new Difference(Severity.EXPLAIN, "7I", "Reversals by reason do not add up to GSTR-3B 4(B)", rev9.minus(rev3b), Line.Kind.TAX,
                    "Table 7 (reversals split by rule) totals differently from GSTR-3B 4(B)(1)+4(B)(2) for the year ("
                            + Money.format(rev9.tax()) + " against " + Money.format(rev3b.tax()) + " in tax). "
                            + (split ? "Split the reversals of this year's credit into 7A–7H. Reversals of an earlier year's credit are not reported in table 7 from FY 2024-25, so 4(B) can rightly be higher by that much."
                                    : "Split every 3B reversal into 7A–7H, or explain the gap.")));
        }
        Amount d8 = g9.get("8D");
        if (d8.tax() < -tol) {
            diffs.add(new Difference(Severity.ACTION, "8D", "ITC availed exceeds GSTR-2B", d8, Line.Kind.TAX,
                    (split ? "6B plus 8C is more than the ITC GSTR-2B shows for this year's invoices. Check first that last year's credit is entered in 6A1, that reclaimed credit is in 6H, and that this year's invoices in next year's GSTR-2B are added at 8A."
                            : "6B+6H (plus 8C) is more than the ITC GSTR-2B shows. Check first how much of 6H is credit validly reclaimed: up to FY 2023-24 the form counts it in 8B although GSTR-2B does not show it again."
                                    + (w.layout() == FormLayout.ECO_ROWS ? " Last year's credit taken this year is in 6B too, but not in 8A once you take it out." : ""))
                            + " Check the invoices behind the rest: under section 16(2)(aa) of the CGST Act, ITC is restricted to invoices the supplier has furnished."));
        } else if (d8.tax() > tol) {
            Amount unexplained = d8.minus(g9.get("8E")).minus(g9.get("8F"));
            if (!unexplained.within(tol)) {
                diffs.add(new Difference(Severity.EXPLAIN, "8D", "GSTR-2B shows ITC you did not avail", d8, Line.Kind.TAX,
                        "The gap is " + Money.format(unexplained.tax()) + " in tax after 8E (not availed) and 8F (ineligible). ITC not availed in time lapses; account for the rest in 8C, 8E or 8F."
                                + (split ? " If this year's GSTR-2B also lists last year's invoices, enter that credit at 8A so that it is taken out." : "")));
            }
        }
        Amount i8 = g9.get("8I");
        if (!i8.within(tol)) {
            diffs.add(new Difference(i8.tax() < 0 ? Severity.ACTION : Severity.EXPLAIN, "8I", "IGST on imports paid and availed differ", i8, Line.Kind.TAX,
                    i8.tax() < 0 ? "More IGST on imports availed (6E" + (split ? " plus 8H1" : "") + ") than paid on bills of entry (8G). Check the bills of entry."
                            : "IGST paid on imports (8G) exceeds what was availed (6E" + (split ? " plus 8H1" : "") + "): enter "
                                    + (split ? "credit taken in the next year in 8H1 and credit not taken in 8J." : "what is still available in 8J, or it lapses.")));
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
                            + "Explain each reason in table 8 of GSTR-9C. Credit and debit notes on non-taxable supplies (GSTR-9 5H–5K) also show up here."
                            + (w.layout() == FormLayout.ECO_ROWS ? " So do supplies under section 9(5) (GSTR-9 4G1 and 5C1): GSTR-9C has a row for them only from FY 2024-25." : "")));
        }
        Amount f12 = g9c.get("12F");
        Amount earlier = w.input(Input.ITC_EARLIER_FY);
        Amount prev = w.input(Input.ITC_PREV_FY).plus(w.input(Input.ITC_PREV_FY_IMPORTS));
        // 12B beyond 6A1 can be an earlier year's credit reclaimed under rule 37 or 37A: that is in 6H, so 7J holds it (GSTN FAQ 25).
        Amount reclaimedEarlier = capped(earlier.minus(prev), w.input(Input.ITC_RECLAIMED));
        Amount leftOut = earlier.minus(reclaimedEarlier);
        if (w.layout().has(FormLayout.CURRENT_YEAR_ITC) && !leftOut.isZero()) {
            // 12D adds 12B but 7J leaves out its 6A1 part, so 12F is short by that part. Judge what is left, or the two could hide each other.
            Amount rest = f12.plus(leftOut);
            boolean clean = rest.within(tol);
            long in6a1 = prev.tax();
            boolean fill6a1 = !clean && rest.tax() > 0 && in6a1 < leftOut.tax();
            String in6h = reclaimedEarlier.isZero() ? "" : " and 6H can hold " + Money.format(reclaimedEarlier.tax()) + " of it as reclaims under rule 37 or 37A";
            diffs.add(new Difference(!clean && rest.tax() > 0 ? Severity.ACTION : Severity.EXPLAIN, "9C 12F", "Un-reconciled input tax credit", f12, Line.Kind.TAX,
                    fill6a1 ? "12B says " + Money.format(earlier.tax()) + " in tax of earlier years' credit was claimed this year, but GSTR-9 6A1 holds "
                            + Money.format(in6a1) + in6h + ". The rest still counts as this year's credit in 7J. Enter it in 6A1 (Year inputs) first, then read this line again. "
                            + "A reclaim under rule 37 or 37A stays in 6H, not 6A1."
                    : "12B adds " + Money.format(leftOut.tax()) + " in tax of earlier years' credit" + (reclaimedEarlier.isZero() ? "" : " besides " + Money.format(reclaimedEarlier.tax()) + " reclaimed in 6H")
                            + ", and from FY 2024-25 GSTR-9 7J leaves that credit out, so 12F is short by the same amount. Give that as a reason in table 13 of GSTR-9C. "
                            + (clean ? "Nothing else is un-reconciled."
                                    : "Besides that, " + Money.format(Math.abs(rest.tax())) + " in tax is un-reconciled: " + (rest.tax() > 0
                                            ? "the annual return claims more than the books carry. Credit without support in the books is liable to be reversed (table 16)."
                                            : "the books carry more than the annual return claims, or the heads differ. Explain that too."))));
        } else if (!f12.within(tol)) {
            diffs.add(new Difference(f12.tax() > 0 ? Severity.ACTION : Severity.EXPLAIN, "9C 12F", "Un-reconciled input tax credit", f12, Line.Kind.TAX,
                    f12.tax() > 0 ? "The annual return claims more net ITC (7J) than the books carry. Explain in table 13 of GSTR-9C; ITC claimed without support in the books is liable to be reversed (table 16)."
                            : "The books carry more ITC than the annual return claims: credit not availed, booked to the wrong year, or blocked"
                                    + (w.layout().has(FormLayout.CURRENT_YEAR_ITC) ? ", or last year's credit (GSTR-9 6A1) that was booked in this year" : "")
                                    + ". Explain in table 13 of GSTR-9C."));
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

    /** Tax head by tax head: {@code a}, but no less than zero and no more than {@code cap}. */
    private static Amount capped(Amount a, Amount cap) {
        return Amount.ofTax(Math.max(0, Math.min(a.igst(), cap.igst())), Math.max(0, Math.min(a.cgst(), cap.cgst())),
                Math.max(0, Math.min(a.sgst(), cap.sgst())), Math.max(0, Math.min(a.cess(), cap.cess())));
    }

    private static String monthName(YearMonth m) {
        return m.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + m.getYear();
    }
}
