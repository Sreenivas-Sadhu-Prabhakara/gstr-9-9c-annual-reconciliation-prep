package openmsme.gstr9.domain;

/**
 * One difference the preparer has to fix or explain before filing.
 * ACTION = likely wrong or a short payment; fix or pay before filing.
 * EXPLAIN = a genuine difference to explain (for 9C, in tables 6, 8 or 13).
 * CHECK = worth a look; often fine.
 */
public record Difference(Severity severity, String ref, String title, Amount amount, Line.Kind columns, String detail) {

    public enum Severity {
        ACTION, EXPLAIN, CHECK
    }
}
