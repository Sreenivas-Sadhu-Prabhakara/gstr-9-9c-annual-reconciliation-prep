package openmsme.gstr9.domain;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Everything for one GSTIN and one financial year: the monthly return figures,
 * the year-level inputs, the trial balance, and the preparer's settings.
 */
public final class Workbook {

    /** Defaults only — the thresholds are set by notification each year; check current rules. */
    public static final long DEFAULT_GSTR9_THRESHOLD = 2_00_00_000_00L;   // ₹2 crore in paise
    public static final long DEFAULT_GSTR9C_THRESHOLD = 5_00_00_000_00L;  // ₹5 crore in paise
    public static final long DEFAULT_TOLERANCE = 100;                     // ₹1, for rounding

    private final String id;
    private String gstin;
    private String legalName;
    private FinancialYear fy;
    private final Map<Line, TreeMap<YearMonth, Amount>> entries = new EnumMap<>(Line.class);
    private final Map<Input, Amount> inputs = new EnumMap<>(Input.class);
    private final Map<String, TbAccount> tb = new LinkedHashMap<>();
    private long tolerance = DEFAULT_TOLERANCE;
    private long gstr9Threshold = DEFAULT_GSTR9_THRESHOLD;
    private long gstr9cThreshold = DEFAULT_GSTR9C_THRESHOLD;
    /** Aggregate turnover on the PAN across all GSTINs, if the preparer gives it; -1 = use this GSTIN's 5N. */
    private long aggregateTurnover = -1;
    /** False when the saved year inputs were last looked at under an earlier form layout. */
    private boolean inputsReviewed = true;

    public Workbook(String id, String gstin, String legalName, FinancialYear fy) {
        this.id = id;
        setHeader(gstin, legalName, fy);
    }

    public void setHeader(String gstin, String legalName, FinancialYear fy) {
        String g = gstin == null ? "" : gstin.trim().toUpperCase(java.util.Locale.ROOT);
        // Format only: two-digit state code then thirteen letters/digits. The checksum is not verified.
        if (!g.matches("[0-9]{2}[A-Z0-9]{13}")) {
            throw new IllegalArgumentException("GSTIN \"" + gstin + "\" should be 15 characters: a 2-digit state code then 13 letters or digits");
        }
        if (fy == null) {
            throw new IllegalArgumentException("financial year is required");
        }
        if (this.fy != null && !this.fy.equals(fy) && !entries.isEmpty()) {
            throw new IllegalStateException("clear the imported return figures before changing the financial year");
        }
        if (this.fy != null) {
            for (Input in : inputs.keySet()) {
                if (!in.appliesTo(fy)) {
                    throw new IllegalStateException("clear the figure in row " + in.ref() + " first: GSTR-9 for " + fy + " has no such row");
                }
            }
            if (FormLayout.of(this.fy) != FormLayout.of(fy) && !inputs.isEmpty()) {
                this.inputsReviewed = false;
            }
        }
        this.gstin = g;
        this.legalName = legalName == null ? "" : legalName.trim();
        this.fy = fy;
    }

    public void setSettings(long tolerance, long gstr9Threshold, long gstr9cThreshold, long aggregateTurnover) {
        if (tolerance < 0 || gstr9Threshold < 0 || gstr9cThreshold < 0) {
            throw new IllegalArgumentException("tolerance and thresholds cannot be negative");
        }
        this.tolerance = tolerance;
        this.gstr9Threshold = gstr9Threshold;
        this.gstr9cThreshold = gstr9cThreshold;
        this.aggregateTurnover = aggregateTurnover < 0 ? -1 : aggregateTurnover;
    }

    public String id() {
        return id;
    }

    public String gstin() {
        return gstin;
    }

    public String legalName() {
        return legalName;
    }

    public FinancialYear fy() {
        return fy;
    }

    public FormLayout layout() {
        return FormLayout.of(fy);
    }

    public boolean inputsReviewed() {
        return inputsReviewed;
    }

    public void setInputsReviewed(boolean reviewed) {
        this.inputsReviewed = reviewed;
    }

    public long tolerance() {
        return tolerance;
    }

    public long gstr9Threshold() {
        return gstr9Threshold;
    }

    public long gstr9cThreshold() {
        return gstr9cThreshold;
    }

    public long aggregateTurnover() {
        return aggregateTurnover;
    }

    // ---------- monthly figures ----------

    /** Sets one month's figure for one line, replacing what was there. A zero amount removes it. */
    public void put(Line line, YearMonth month, Amount a) {
        if (!fy.contains(month)) {
            throw new IllegalArgumentException(month + " is outside financial year " + fy + " (April " + fy.startYear()
                    + " to March " + (fy.startYear() + 1) + ")");
        }
        line.checkYear(fy);
        line.check(a);
        TreeMap<YearMonth, Amount> byMonth = entries.computeIfAbsent(line, k -> new TreeMap<>());
        if (a.isZero()) {
            byMonth.remove(month);
            if (byMonth.isEmpty()) {
                entries.remove(line);
            }
        } else {
            byMonth.put(month, a);
        }
    }

    public Amount get(Line line, YearMonth month) {
        TreeMap<YearMonth, Amount> byMonth = entries.get(line);
        return byMonth == null ? Amount.ZERO : byMonth.getOrDefault(month, Amount.ZERO);
    }

    /** The year's total for a line. */
    public Amount total(Line line) {
        TreeMap<YearMonth, Amount> byMonth = entries.get(line);
        return byMonth == null ? Amount.ZERO : Amount.sum(byMonth.values());
    }

    public Map<Line, Map<YearMonth, Amount>> entries() {
        Map<Line, Map<YearMonth, Amount>> out = new EnumMap<>(Line.class);
        entries.forEach((k, v) -> out.put(k, Collections.unmodifiableMap(v)));
        return Collections.unmodifiableMap(out);
    }

    /** True if any figure of this form was imported for this month. */
    public boolean hasMonth(Line.Form form, YearMonth month) {
        for (Map.Entry<Line, TreeMap<YearMonth, Amount>> e : entries.entrySet()) {
            if (e.getKey().form() == form && e.getValue().containsKey(month)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasForm(Line.Form form) {
        return entries.keySet().stream().anyMatch(l -> l.form() == form);
    }

    public void clearEntries(Line.Form form) {
        entries.keySet().removeIf(l -> form == null || l.form() == form);
    }

    // ---------- year-level inputs ----------

    public void setInput(Input in, Amount a) {
        Amount kept = in.check(a);
        if (!kept.isZero() && !in.appliesTo(fy)) {
            throw new IllegalArgumentException("GSTR-9 for " + fy + " has no such row");
        }
        if (kept.isZero()) {
            inputs.remove(in);
        } else {
            inputs.put(in, kept);
        }
    }

    public Amount input(Input in) {
        return inputs.getOrDefault(in, Amount.ZERO);
    }

    public Map<Input, Amount> inputs() {
        return Collections.unmodifiableMap(inputs);
    }

    // ---------- trial balance ----------

    public void putAccount(TbAccount a) {
        tb.put(a.name(), a);
    }

    public void setRole(String account, TbAccount.Role role) {
        TbAccount a = tb.get(account);
        if (a == null) {
            throw new IllegalArgumentException("no account \"" + account + "\" in the trial balance");
        }
        tb.put(account, a.withRole(role));
    }

    public void clearTrialBalance() {
        tb.clear();
    }

    public List<TbAccount> trialBalance() {
        return List.copyOf(tb.values());
    }

    public long tbTotal(TbAccount.Role role) {
        long t = 0;
        for (TbAccount a : tb.values()) {
            if (a.role() == role) {
                t = Math.addExact(t, a.balance());
            }
        }
        return t;
    }

    /** Debit total minus credit total of the whole trial balance; zero when it balances. */
    public long tbImbalance() {
        long d = 0;
        long c = 0;
        for (TbAccount a : tb.values()) {
            d += a.debit();
            c += a.credit();
        }
        return d - c;
    }

    public List<YearMonth> months() {
        return new ArrayList<>(fy.months());
    }
}
