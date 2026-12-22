package openmsme.gstr9.domain;

import static openmsme.gstr9.domain.Line.Kind.TAX;
import static openmsme.gstr9.domain.Line.Kind.VALUE;

/**
 * The GSTR-9C reconciliation statement, Part A, for the three reconciliations
 * the books drive: gross turnover (table 5), taxable turnover (table 7) and
 * input tax credit (table 12). Books figures come from the trial balance roles;
 * annual-return figures come from the computed GSTR-9.
 */
public final class Gstr9c {

    private Gstr9c() {
    }

    public static Sheet compute(Workbook w, Sheet gstr9) {
        Sheet s = new Sheet("GSTR-9C reconciliation statement " + w.fy());
        boolean split = w.layout().has(FormLayout.CURRENT_YEAR_ITC);

        // ---- Table 5: gross turnover ----
        s.table("5", "Reconciliation of gross turnover: audited financial statements to the annual return");
        Amount p = s.add("5", "5A", "Turnover (including exports) as per the audited financial statements", Amount.ofValue(w.tbTotal(TbAccount.Role.TURNOVER)),
                VALUE, "trial balance: TURNOVER accounts, credit - debit");
        for (Input in : Input.values()) {
            if (!in.form().equals("9C") || in.shape() != Input.Shape.VALUE) {
                continue;
            }
            Amount a = w.input(in);
            String how = in.sign() > 0 ? "(+)" : in.sign() < 0 ? "(-)" : "(±)";
            s.add("5", in.ref(), in.label() + " " + how, a, VALUE, "your figure");
            p = in.sign() < 0 ? p.minus(a) : p.plus(a);
        }
        Amount p5 = s.total("5", "5P", "Annual turnover after adjustments", p, VALUE, "A + / - B to O");
        Amount q5 = s.add("5", "5Q", "Turnover as declared in the annual return (GSTR-9 5N)", gstr9.get("5N"), VALUE, "GSTR-9 5N");
        s.total("5", "5R", "Un-reconciled turnover (Q - P)", q5.minus(p5), VALUE, "Q-P; explain in table 6");

        // ---- Table 7: taxable turnover ----
        s.table("7", "Reconciliation of taxable turnover");
        Amount a7 = s.add("7", "7A", "Annual turnover after adjustments (5P)", p5, VALUE, "5P");
        Amount b7 = s.add("7", "7B", "Value of exempted, nil-rated and non-GST supplies",
                gstr9.get("5D").plus(gstr9.get("5E")).plus(gstr9.get("5F")), VALUE, "GSTR-9 5D+5E+5F");
        Amount c7 = s.add("7", "7C", "Zero-rated supplies without payment of tax", gstr9.get("5A").plus(gstr9.get("5B")), VALUE, "GSTR-9 5A+5B");
        Amount d7 = s.add("7", "7D", "Supplies on which tax is to be paid by the recipient on reverse charge", gstr9.get("5C"), VALUE, "GSTR-9 5C");
        // 5C1 came a year before 7D1: for FY 2023-24 the 9C has no row to take it out, and 7F is still 4N - 4G.
        Amount d17 = Amount.ZERO;
        if (split) {
            d17 = s.add("7", "7D1", "Supplies on which tax is to be paid by e-commerce operators under section 9(5) (supplier to report)",
                    gstr9.get("5C1"), VALUE, "GSTR-9 5C1");
        }
        Amount e7 = s.total("7", "7E", "Taxable turnover as per adjustments above (A - B - C - D" + (split ? " - D1)" : ")"),
                a7.minus(b7).minus(c7).minus(d7).minus(d17), VALUE, split ? "A-B-C-D-D1" : "A-B-C-D");
        Amount f7 = s.add("7", "7F", "Taxable turnover as per liability declared in the annual return",
                gstr9.get("4N").minus(gstr9.get("4G")).minus(split ? gstr9.get("4G1") : Amount.ZERO), VALUE, split ? "GSTR-9 4N-4G-4G1" : "GSTR-9 4N-4G");
        s.total("7", "7G", "Un-reconciled taxable turnover (F - E)", f7.minus(e7), VALUE, "F-E; explain in table 8");

        // ---- Table 12: input tax credit ----
        s.table("12", "Reconciliation of net input tax credit");
        Amount a12 = s.add("12", "12A", "ITC availed as per the audited financial statements or books of account",
                Amount.ofTax(w.tbTotal(TbAccount.Role.ITC_IGST), w.tbTotal(TbAccount.Role.ITC_CGST), w.tbTotal(TbAccount.Role.ITC_SGST),
                        w.tbTotal(TbAccount.Role.ITC_CESS)), TAX, "trial balance: ITC accounts, debit - credit");
        Amount b12 = s.add("12", "12B", "ITC booked in earlier years, claimed in this year (+)", w.input(Input.ITC_EARLIER_FY), TAX, "your figure");
        Amount c12 = s.add("12", "12C", "ITC booked in this year, to be claimed in later years (-)", w.input(Input.ITC_LATER_FY), TAX, "your figure");
        Amount d12 = s.total("12", "12D", "ITC availed as per the books (A + B - C)", a12.plus(b12).minus(c12), TAX, "A+B-C");
        Amount e12 = s.add("12", "12E", "ITC claimed in the annual return (GSTR-9 7J)", gstr9.get("7J"), TAX, "GSTR-9 7J");
        s.total("12", "12F", "Un-reconciled ITC (E - D)", e12.minus(d12), TAX, "E-D; explain in table 13");
        return s;
    }
}
