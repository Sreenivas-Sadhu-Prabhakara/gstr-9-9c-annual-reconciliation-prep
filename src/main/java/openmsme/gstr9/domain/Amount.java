package openmsme.gstr9.domain;

/**
 * One line of a GST return: the taxable (or other) value and the tax under each
 * head, all in paise. Lines that carry only a value or only tax leave the other
 * fields at zero.
 */
public record Amount(long value, long igst, long cgst, long sgst, long cess) {

    public static final Amount ZERO = new Amount(0, 0, 0, 0, 0);

    public static Amount ofValue(long value) {
        return new Amount(value, 0, 0, 0, 0);
    }

    public static Amount ofTax(long igst, long cgst, long sgst, long cess) {
        return new Amount(0, igst, cgst, sgst, cess);
    }

    public Amount plus(Amount o) {
        return new Amount(Math.addExact(value, o.value), Math.addExact(igst, o.igst), Math.addExact(cgst, o.cgst),
                Math.addExact(sgst, o.sgst), Math.addExact(cess, o.cess));
    }

    public Amount minus(Amount o) {
        return plus(o.negate());
    }

    public Amount negate() {
        return new Amount(-value, -igst, -cgst, -sgst, -cess);
    }

    public Amount taxOnly() {
        return new Amount(0, igst, cgst, sgst, cess);
    }

    public Amount valueOnly() {
        return ofValue(value);
    }

    /** IGST + CGST + SGST/UTGST + cess. */
    public long tax() {
        return igst + cgst + sgst + cess;
    }

    public boolean isZero() {
        return value == 0 && igst == 0 && cgst == 0 && sgst == 0 && cess == 0;
    }

    /** The largest absolute difference across the five fields, to compare with a tolerance. */
    public long maxAbs() {
        return Math.max(Math.max(Math.abs(value), Math.abs(igst)),
                Math.max(Math.max(Math.abs(cgst), Math.abs(sgst)), Math.abs(cess)));
    }

    public boolean within(long tolerance) {
        return maxAbs() <= tolerance;
    }

    public static Amount sum(Iterable<Amount> amounts) {
        Amount t = ZERO;
        for (Amount a : amounts) {
            t = t.plus(a);
        }
        return t;
    }
}
