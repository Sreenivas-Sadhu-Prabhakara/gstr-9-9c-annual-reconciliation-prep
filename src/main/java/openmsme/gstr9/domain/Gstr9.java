package openmsme.gstr9.domain;

import static openmsme.gstr9.domain.Line.Kind.SUPPLY;
import static openmsme.gstr9.domain.Line.Kind.TAX;
import static openmsme.gstr9.domain.Line.Kind.VALUE;

/**
 * Populates the GSTR-9 tables the year's GSTR-1, GSTR-3B and GSTR-2B figures
 * feed: Part II (tables 4 and 5, outward supplies), Part III (tables 6, 7 and 8,
 * input tax credit) and Part IV (table 9, tax paid). Row references follow the
 * form's layout; transition-credit rows (TRAN-1/TRAN-2) are left out because
 * they concern only the first years of GST. The rows and formulas that changed
 * with the forms are picked by {@link FormLayout}.
 */
public final class Gstr9 {

    private Gstr9() {
    }

    public static Sheet compute(Workbook w) {
        Sheet s = new Sheet("GSTR-9 annual return " + w.fy());
        boolean eco = w.layout().has(FormLayout.ECO_ROWS);
        boolean split = w.layout().has(FormLayout.CURRENT_YEAR_ITC);

        // ---- Table 4: outward supplies on which tax is payable ----
        s.table("4", "Outward supplies, advances and inward supplies on which tax is payable");
        Amount a4 = s.add("4", "4A", "Supplies made to unregistered persons (B2C)", w.total(Line.B2C), SUPPLY, "GSTR-1 B2C");
        Amount b4 = s.add("4", "4B", "Supplies made to registered persons (B2B)", w.total(Line.B2B), SUPPLY, "GSTR-1 B2B");
        Amount c4 = s.add("4", "4C", "Zero-rated supply (export) on payment of tax", w.total(Line.EXP_WPAY), SUPPLY, "GSTR-1 exports with payment");
        Amount d4 = s.add("4", "4D", "Supply to SEZs on payment of tax", w.total(Line.SEZ_WPAY), SUPPLY, "GSTR-1 SEZ with payment");
        Amount e4 = s.add("4", "4E", "Deemed exports", w.total(Line.DEEMED), SUPPLY, "GSTR-1 deemed exports");
        Amount f4 = s.add("4", "4F", "Advances on which tax has been paid but invoice not issued", w.total(Line.ADV), SUPPLY, "GSTR-1 advances (net)");
        Amount g4 = s.add("4", "4G", "Inward supplies on which tax is to be paid on reverse charge", w.total(Line.T31D), SUPPLY, "GSTR-3B 3.1(d)");
        Amount g14 = Amount.ZERO;
        if (eco) {
            g14 = s.add("4", "4G1", "Supplies on which e-commerce operator is required to pay tax under section 9(5) (operator to report)",
                    w.total(Line.T311I), SUPPLY, "GSTR-3B 3.1.1(i)");
        }
        Amount h4 = s.total("4", "4H", eco ? "Sub-total (A to G1)" : "Sub-total (A to G)",
                a4.plus(b4).plus(c4).plus(d4).plus(e4).plus(f4).plus(g4).plus(g14), SUPPLY, eco ? "A+B+C+D+E+F+G+G1" : "A+B+C+D+E+F+G");
        Amount i4 = s.add("4", "4I", "Credit notes issued (-)", w.total(Line.CN), SUPPLY, "GSTR-1 credit notes");
        Amount j4 = s.add("4", "4J", "Debit notes issued (+)", w.total(Line.DN), SUPPLY, "GSTR-1 debit notes");
        Amount k4 = s.add("4", "4K", "Supplies / tax declared through amendments (+)", w.total(Line.AMD_PLUS), SUPPLY, "GSTR-1 amendments (+)");
        Amount l4 = s.add("4", "4L", "Supplies / tax reduced through amendments (-)", w.total(Line.AMD_MINUS), SUPPLY, "GSTR-1 amendments (-)");
        Amount m4 = s.total("4", "4M", "Sub-total (I to L)", j4.plus(k4).minus(i4).minus(l4), SUPPLY, "J+K-I-L");
        Amount n4 = s.total("4", "4N", "Supplies and advances on which tax is to be paid (H + M)", h4.plus(m4), SUPPLY, "H+M");

        // ---- Table 5: outward supplies on which tax is not payable ----
        s.table("5", "Outward supplies on which tax is not payable");
        Amount a5 = s.add("5", "5A", "Zero-rated supply (export) without payment of tax", w.total(Line.EXP_WOPAY), VALUE, "GSTR-1 exports without payment");
        Amount b5 = s.add("5", "5B", "Supply to SEZs without payment of tax", w.total(Line.SEZ_WOPAY), VALUE, "GSTR-1 SEZ without payment");
        Amount c5 = s.add("5", "5C", "Supplies on which tax is to be paid by the recipient on reverse charge", w.total(Line.RCM_OUT), VALUE, "GSTR-1 reverse-charge supplies");
        Amount c15 = Amount.ZERO;
        if (eco) {
            c15 = s.add("5", "5C1", "Supplies on which tax is to be paid by e-commerce operators under section 9(5) (supplier to report)",
                    w.total(Line.ECO_OUT), VALUE, "GSTR-1 table 14(b)");
        }
        Amount d5 = s.add("5", "5D", "Exempted", w.total(Line.EXEMPT), VALUE, "GSTR-1 exempted");
        Amount e5 = s.add("5", "5E", "Nil rated", w.total(Line.NIL), VALUE, "GSTR-1 nil-rated");
        Amount f5 = s.add("5", "5F", "Non-GST supply", w.total(Line.NONGST), VALUE, "GSTR-1 non-GST");
        Amount g5 = s.total("5", "5G", "Sub-total (A to F)", a5.plus(b5).plus(c5).plus(c15).plus(d5).plus(e5).plus(f5), VALUE,
                eco ? "A+B+C+C1+D+E+F" : "A+B+C+D+E+F");
        Amount h5 = s.add("5", "5H", "Credit notes issued (-)", w.total(Line.CN_NT), VALUE, "GSTR-1 credit notes, not taxable");
        Amount i5 = s.add("5", "5I", "Debit notes issued (+)", w.total(Line.DN_NT), VALUE, "GSTR-1 debit notes, not taxable");
        Amount j5 = s.add("5", "5J", "Supplies declared through amendments (+)", w.total(Line.AMD_NT_PLUS), VALUE, "GSTR-1 amendments (+), not taxable");
        Amount k5 = s.add("5", "5K", "Supplies reduced through amendments (-)", w.total(Line.AMD_NT_MINUS), VALUE, "GSTR-1 amendments (-), not taxable");
        Amount l5 = s.total("5", "5L", "Sub-total (H to K)", i5.plus(j5).minus(h5).minus(k5), VALUE, "I+J-H-K");
        Amount m5 = s.total("5", "5M", "Turnover on which tax is not to be paid (G + L)", g5.plus(l5), VALUE, "G+L");
        s.total("5", "5N", "Total turnover, including advances (4N + 5M - 4G" + (eco ? " - 4G1)" : ")"), n4.plus(m5).minus(g4).minus(g14), VALUE,
                eco ? "4N+5M-4G-4G1" : "4N+5M-4G");

        // ---- Table 6: ITC availed ----
        s.table("6", "Input tax credit availed during the financial year");
        Amount a6 = s.total("6", "6A", "Total ITC availed through GSTR-3B (table 4A)",
                w.total(Line.T4A1).plus(w.total(Line.T4A2)).plus(w.total(Line.T4A3)).plus(w.total(Line.T4A4)).plus(w.total(Line.T4A5)),
                TAX, "GSTR-3B 4(A)(1) to 4(A)(5)");
        Amount prev = w.input(Input.ITC_PREV_FY);
        Amount prevImports = w.input(Input.ITC_PREV_FY_IMPORTS);
        Amount net = a6;
        if (split) {
            Amount a16 = s.add("6", "6A1", "ITC of the preceding year availed in this year, included in 6A (other than reclaims under rules 37 and 37A)",
                    prev.plus(prevImports), TAX, "your figures");
            net = s.total("6", "6A2", "Net ITC of the financial year (A - A1)", a6.minus(a16), TAX, "A-A1; split over 6B to 6H");
        }
        Amount reclaimed = w.input(Input.ITC_RECLAIMED);
        Amount b6 = w.total(Line.T4A5).minus(reclaimed).minus(prev).taxOnly();
        String of6b = split ? "4(A)(5) - its part of 6A1 - 6H" : "4(A)(5) - 6H";
        Amount cg = w.input(Input.ITC_CAPITAL_GOODS);
        Amount sv = w.input(Input.ITC_INPUT_SERVICES);
        s.add("6", "6B-I", "Inward supplies other than imports and reverse charge: inputs", b6.minus(cg).minus(sv), TAX, of6b + " - capital goods - input services");
        s.add("6", "6B-CG", "… capital goods", cg, TAX, "your break-up");
        s.add("6", "6B-IS", "… input services", sv, TAX, "your break-up");
        s.total("6", "6B", "Inward supplies other than imports and reverse charge (total)", b6, TAX, of6b);
        Amount c6 = s.add("6", "6C", "Inward supplies from unregistered persons liable to reverse charge", w.input(Input.ITC_RCM_UNREGISTERED), TAX, "your break-up of 4(A)(3)");
        Amount d6 = s.add("6", "6D", "Inward supplies from registered persons liable to reverse charge", w.total(Line.T4A3).minus(c6), TAX, "4(A)(3) - 6C");
        Amount e6 = s.add("6", "6E", "Import of goods (including supplies from SEZs)", w.total(Line.T4A1).minus(prevImports), TAX,
                split ? "GSTR-3B 4(A)(1) - its part of 6A1" : "GSTR-3B 4(A)(1)");
        Amount f6 = s.add("6", "6F", "Import of services (excluding inward supplies from SEZs)", w.total(Line.T4A2), TAX, "GSTR-3B 4(A)(2)");
        Amount g6 = s.add("6", "6G", "Input tax credit received from ISD", w.total(Line.T4A4), TAX, "GSTR-3B 4(A)(4)");
        Amount h6 = s.add("6", "6H", split ? "ITC reclaimed under the provisions of the Act" : "ITC reclaimed (other than B above)", reclaimed, TAX, "your figure");
        Amount i6 = s.total("6", "6I", "Sub-total (B to H)", b6.plus(c6).plus(d6).plus(e6).plus(f6).plus(g6).plus(h6), TAX, "B+C+D+E+F+G+H");
        s.total("6", "6J", split ? "Difference (I - A2)" : "Difference (I - A)", i6.minus(net), TAX, "should be zero");
        Amount m6 = s.add("6", "6M", split ? "ITC availed through ITC-01, ITC-02 and ITC-02A" : "Any other ITC availed but not specified above", w.input(Input.ITC_OTHER), TAX, "your figure");
        Amount o6 = s.total("6", "6O", "Total ITC availed (I + M)", i6.plus(m6), TAX, "I+M (transition rows K, L omitted)");

        // ---- Table 7: ITC reversed and ineligible ----
        s.table("7", "Input tax credit reversed and ineligible ITC");
        Amount i7 = Amount.ZERO;
        i7 = i7.plus(s.add("7", "7A", "As per rule 37", w.input(Input.REV_RULE37), TAX, "your figure"));
        if (split) {
            i7 = i7.plus(s.add("7", "7A1", "As per rule 37A", w.input(Input.REV_RULE37A), TAX, "your figure"));
            i7 = i7.plus(s.add("7", "7A2", "As per rule 38", w.input(Input.REV_RULE38), TAX, "your figure"));
        }
        i7 = i7.plus(s.add("7", "7B", "As per rule 39", w.input(Input.REV_RULE39), TAX, "your figure"));
        i7 = i7.plus(s.add("7", "7C", "As per rule 42", w.input(Input.REV_RULE42), TAX, "your figure"));
        i7 = i7.plus(s.add("7", "7D", "As per rule 43", w.input(Input.REV_RULE43), TAX, "your figure"));
        i7 = i7.plus(s.add("7", "7E", "As per section 17(5)", w.input(Input.REV_17_5), TAX, "your figure"));
        i7 = i7.plus(s.add("7", "7H", "Other reversal", w.input(Input.REV_OTHER), TAX, "your figure"));
        s.total("7", "7I", "Total ITC reversed", i7, TAX, "A to H");
        s.total("7", "7J", "Net ITC available for utilisation (6O - 7I)", o6.minus(i7), TAX, "6O-7I");

        // ---- Table 8: other ITC information ----
        s.table("8", "Other ITC related information");
        // From FY 2023-24 the form's 8A holds this year's invoices only (Notification 12/2024-CT, para 39).
        Amount a8 = s.add("8", "8A", "ITC as per GSTR-2B" + (eco ? ", invoices of this year" : ""),
                w.total(Line.ITC_2B).minus(w.input(Input.ITC_2B_LAST_YEAR)).plus(w.input(Input.ITC_2B_NEXT_YEAR)), TAX,
                eco ? "GSTR-2B, months of the year - last year's invoices + this year's in next year's GSTR-2B" : "GSTR-2B, months of the year");
        Amount b8 = split ? s.add("8", "8B", "ITC as per 6B above", b6, TAX, "6B")
                : s.add("8", "8B", "ITC as per sum of 6B and 6H above", b6.plus(h6), TAX, "6B+6H");
        Amount c8 = s.add("8", "8C", "ITC on this year's inward supplies availed in the next year", w.input(Input.ITC_NEXT_FY), TAX, "your figure");
        s.total("8", "8D", "Difference [A - (B + C)]", a8.minus(b8.plus(c8)), TAX, "A-(B+C)");
        Amount e8 = s.add("8", "8E", "ITC available but not availed", w.input(Input.ITC_NOT_AVAILED), TAX, "your figure");
        Amount f8 = s.add("8", "8F", "ITC available but ineligible", w.input(Input.ITC_INELIGIBLE), TAX, "your figure");
        Amount g8 = s.add("8", "8G", "IGST paid on import of goods (including supplies from SEZ)", w.input(Input.IGST_IMPORTS_PAID), TAX, "your figure (bills of entry)");
        Amount h8 = s.add("8", "8H", "IGST credit availed on import of goods (as per 6E)" + (split ? " in the financial year" : ""), e6, TAX, "6E");
        Amount h18 = Amount.ZERO;
        if (split) {
            h18 = s.add("8", "8H1", "IGST credit availed on import of goods in the next financial year", w.input(Input.IMPORT_NEXT_FY), TAX, "your figure");
        }
        s.total("8", "8I", split ? "Difference [G - (H + H1)]" : "Difference (G - H)", g8.minus(h8).minus(h18), TAX, split ? "G-(H+H1)" : "G-H");
        Amount j8 = s.add("8", "8J", "ITC available but not availed on import of goods", w.input(Input.IMPORT_NOT_AVAILED), TAX, "your figure");
        s.total("8", "8K", "Total ITC to be lapsed in the current year (E + F + J)", e8.plus(f8).plus(j8), TAX, "E+F+J");

        // ---- Table 9: tax paid ----
        s.table("9", "Details of tax paid as declared in returns filed during the year");
        s.add("9", "9-PAYABLE", "Tax payable", w.total(Line.PAYABLE), TAX, "GSTR-3B 6.1");
        s.add("9", "9-CASH", "Paid through cash", w.total(Line.PAID_CASH), TAX, "GSTR-3B 6.1");
        s.add("9", "9-ITC", "Paid through ITC", w.total(Line.PAID_ITC), TAX, "GSTR-3B 6.1");
        s.add("9", "9-INTEREST", "Interest", w.total(Line.INTEREST), TAX, "GSTR-3B 5.1");
        s.add("9", "9-LATEFEE", "Late fee", w.total(Line.LATE_FEE), TAX, "GSTR-3B 5.1");
        return s;
    }
}
