package openmsme.gstr9.domain;

import java.util.Locale;

/**
 * One account of the trial balance and the role it plays in GSTR-9C. Turnover
 * is read as credit minus debit, input tax as debit minus credit.
 */
public record TbAccount(String name, long debit, long credit, Role role) {

    public enum Role {
        TURNOVER("Turnover (revenue from supplies)"),
        ITC_IGST("Input tax credit — IGST"),
        ITC_CGST("Input tax credit — CGST"),
        ITC_SGST("Input tax credit — SGST/UTGST"),
        ITC_CESS("Input tax credit — cess"),
        NONE("Not used in the reconciliation");

        private final String label;

        Role(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public static Role parse(String raw) {
            String s = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
            if (s.isEmpty()) {
                return null;
            }
            for (Role r : values()) {
                if (r.name().equals(s)) {
                    return r;
                }
            }
            throw new IllegalArgumentException("role \"" + raw + "\" must be one of TURNOVER, ITC_IGST, ITC_CGST, ITC_SGST, ITC_CESS, NONE");
        }

        /**
         * A first guess from the account name, which the preparer confirms. Only
         * obvious names are matched; everything else is NONE.
         */
        public static Role guess(String account) {
            String n = account.toLowerCase(Locale.ROOT);
            boolean input = n.contains("input") || n.contains("itc") || n.contains("credit ledger");
            if (input && n.contains("igst")) {
                return ITC_IGST;
            }
            if (input && n.contains("cgst")) {
                return ITC_CGST;
            }
            if (input && (n.contains("sgst") || n.contains("utgst"))) {
                return ITC_SGST;
            }
            if (input && n.contains("cess")) {
                return ITC_CESS;
            }
            if (n.contains("output") || n.contains("payable") || n.contains("purchase")) {
                return NONE;
            }
            if (n.contains("sales") || n.contains("revenue from operations") || n.contains("turnover")
                    || n.contains("service income") || n.contains("job work income")) {
                return TURNOVER;
            }
            return NONE;
        }
    }

    public TbAccount {
        name = name == null ? "" : name.trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("account name is empty");
        }
        if (debit < 0 || credit < 0) {
            throw new IllegalArgumentException("account " + name + ": debit and credit are entered as positive amounts");
        }
        role = role == null ? Role.guess(name) : role;
    }

    public TbAccount withRole(Role r) {
        return new TbAccount(name, debit, credit, r);
    }

    /** The balance in the direction its role reads: credit for turnover, debit for input tax. */
    public long balance() {
        return role == Role.TURNOVER ? credit - debit : debit - credit;
    }
}
