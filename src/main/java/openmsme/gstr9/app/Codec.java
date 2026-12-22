package openmsme.gstr9.app;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import openmsme.gstr9.domain.Amount;
import openmsme.gstr9.domain.Book;
import openmsme.gstr9.domain.Difference;
import openmsme.gstr9.domain.FinancialYear;
import openmsme.gstr9.domain.Input;
import openmsme.gstr9.domain.Line;
import openmsme.gstr9.domain.Money;
import openmsme.gstr9.domain.Reconciler;
import openmsme.gstr9.domain.Sheet;
import openmsme.gstr9.domain.TbAccount;
import openmsme.gstr9.domain.Workbook;

/**
 * Converts the domain to and from the plain maps and lists {@link Json} reads
 * and writes. The data file keeps whole paise as integers; the views sent to the
 * interface carry formatted rupee strings, so the browser does no arithmetic.
 */
final class Codec {

    static final int FORMAT = 1;
    private static final String[] HEADS = {"value", "igst", "cgst", "sgst", "cess"};

    private Codec() {
    }

    // ---------- the data file ----------

    static Map<String, Object> book(Book book) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("format", FORMAT);
        m.put("nextId", book.nextId());
        List<Object> list = new ArrayList<>();
        for (Workbook w : book.workbooks()) {
            list.add(workbook(w));
        }
        m.put("workbooks", list);
        return m;
    }

    static Book book(Map<String, Object> m) {
        int format = integer(m, "format", FORMAT);
        if (format != FORMAT) {
            throw new IllegalArgumentException("data file format " + format + " is not one this version reads");
        }
        Book book = new Book();
        List<Workbook> loaded = new ArrayList<>();
        for (Object o : list(m, "workbooks")) {
            loaded.add(workbook(asMap(o)));
        }
        book.restore(loaded, integer(m, "nextId", 1));
        return book;
    }

    static Map<String, Object> workbook(Workbook w) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", w.id());
        m.put("gstin", w.gstin());
        m.put("legalName", w.legalName());
        m.put("fy", w.fy().toString());
        m.put("tolerance", w.tolerance());
        m.put("gstr9Threshold", w.gstr9Threshold());
        m.put("gstr9cThreshold", w.gstr9cThreshold());
        m.put("aggregateTurnover", w.aggregateTurnover());
        m.put("inputsReviewed", w.inputsReviewed());
        List<Object> entries = new ArrayList<>();
        w.entries().forEach((line, byMonth) -> byMonth.forEach((month, a) -> {
            Map<String, Object> e = paise(a);
            e.put("line", line.name());
            e.put("month", month.toString());
            entries.add(e);
        }));
        m.put("entries", entries);
        Map<String, Object> inputs = new LinkedHashMap<>();
        w.inputs().forEach((k, v) -> inputs.put(k.name(), paise(v)));
        m.put("inputs", inputs);
        List<Object> tb = new ArrayList<>();
        for (TbAccount a : w.trialBalance()) {
            Map<String, Object> am = new LinkedHashMap<>();
            am.put("name", a.name());
            am.put("debit", a.debit());
            am.put("credit", a.credit());
            am.put("role", a.role().name());
            tb.add(am);
        }
        m.put("trialBalance", tb);
        return m;
    }

    static Workbook workbook(Map<String, Object> m) {
        Workbook w = new Workbook(str(m, "id"), str(m, "gstin"), str(m, "legalName"), FinancialYear.parse(str(m, "fy")));
        w.setSettings(lng(m, "tolerance", Workbook.DEFAULT_TOLERANCE), lng(m, "gstr9Threshold", Workbook.DEFAULT_GSTR9_THRESHOLD),
                lng(m, "gstr9cThreshold", Workbook.DEFAULT_GSTR9C_THRESHOLD), lng(m, "aggregateTurnover", -1));
        for (Object o : list(m, "entries")) {
            Map<String, Object> e = asMap(o);
            w.put(Line.valueOf(str(e, "line")), YearMonth.parse(str(e, "month")), paise(e));
        }
        Object inputs = m.get("inputs");
        if (inputs != null) {
            asMap(inputs).forEach((k, v) -> w.setInput(Input.valueOf(k), paise(asMap(v))));
        }
        // Files from before the FY 2024-25 form was known have no such key: ask the preparer to look again.
        w.setInputsReviewed(Boolean.TRUE.equals(m.get("inputsReviewed")));
        for (Object o : list(m, "trialBalance")) {
            Map<String, Object> a = asMap(o);
            w.putAccount(new TbAccount(str(a, "name"), lng(a, "debit", 0), lng(a, "credit", 0), TbAccount.Role.valueOf(str(a, "role"))));
        }
        return w;
    }

    private static Map<String, Object> paise(Amount a) {
        Map<String, Object> m = new LinkedHashMap<>();
        long[] v = {a.value(), a.igst(), a.cgst(), a.sgst(), a.cess()};
        for (int i = 0; i < HEADS.length; i++) {
            if (v[i] != 0) {
                m.put(HEADS[i], v[i]);
            }
        }
        return m;
    }

    private static Amount paise(Map<String, Object> m) {
        return new Amount(lng(m, "value", 0), lng(m, "igst", 0), lng(m, "cgst", 0), lng(m, "sgst", 0), lng(m, "cess", 0));
    }

    // ---------- views for the interface ----------

    /** An amount typed by a person: rupees as text in each field. */
    static Amount typed(Map<String, Object> m) {
        long[] v = new long[HEADS.length];
        for (int i = 0; i < HEADS.length; i++) {
            v[i] = Money.parse(str(m, HEADS[i]));
        }
        return new Amount(v[0], v[1], v[2], v[3], v[4]);
    }

    static Map<String, Object> rupees(Amount a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("value", Money.format(a.value()));
        m.put("igst", Money.format(a.igst()));
        m.put("cgst", Money.format(a.cgst()));
        m.put("sgst", Money.format(a.sgst()));
        m.put("cess", Money.format(a.cess()));
        m.put("tax", Money.format(a.tax()));
        m.put("zero", a.isZero());
        return m;
    }

    static Map<String, Object> summary(Workbook w) {
        Reconciler.Result r = Reconciler.run(w);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", w.id());
        m.put("gstin", w.gstin());
        m.put("legalName", w.legalName());
        m.put("fy", w.fy().toString());
        m.put("action", r.count(Difference.Severity.ACTION));
        m.put("explain", r.count(Difference.Severity.EXPLAIN));
        return m;
    }

    static Map<String, Object> view(Workbook w) {
        Reconciler.Result r = Reconciler.run(w);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", w.id());
        m.put("gstin", w.gstin());
        m.put("legalName", w.legalName());
        m.put("fy", w.fy().toString());
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("tolerance", Money.format(w.tolerance()));
        settings.put("gstr9Threshold", Money.format(w.gstr9Threshold()));
        settings.put("gstr9cThreshold", Money.format(w.gstr9cThreshold()));
        settings.put("aggregateTurnover", w.aggregateTurnover() < 0 ? "" : Money.format(w.aggregateTurnover()));
        m.put("settings", settings);

        Reconciler.Applicability a = r.applicability();
        Map<String, Object> app = new LinkedHashMap<>();
        app.put("aggregateTurnover", Money.format(a.aggregateTurnover()));
        app.put("fromReturn", a.fromReturn());
        app.put("gstr9Mandatory", a.gstr9Mandatory());
        app.put("gstr9cRequired", a.gstr9cRequired());
        app.put("dueDate", a.dueDate().toString());
        app.put("summary", a.summary());
        m.put("applicability", app);

        Map<String, Object> counts = new LinkedHashMap<>();
        for (Difference.Severity s : Difference.Severity.values()) {
            counts.put(s.name(), r.count(s));
        }
        m.put("counts", counts);
        List<Object> diffs = new ArrayList<>();
        for (Difference d : r.differences()) {
            Map<String, Object> dm = new LinkedHashMap<>();
            dm.put("severity", d.severity().name());
            dm.put("ref", d.ref());
            dm.put("title", d.title());
            dm.put("columns", d.columns().name());
            dm.put("amount", rupees(d.amount()));
            dm.put("detail", d.detail());
            diffs.add(dm);
        }
        m.put("differences", diffs);
        m.put("layout", Map.of("since", w.layout().firstYear().toString(), "note", w.layout().note(), "source", w.layout().source()));
        m.put("gstr9", sheet(r.gstr9()));
        m.put("gstr9c", sheet(r.gstr9c()));

        List<Object> outward = new ArrayList<>();
        for (Reconciler.MonthRow mr : r.outward()) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("month", mr.month().toString());
            o.put("hasGstr1", mr.hasGstr1());
            o.put("hasGstr3b", mr.hasGstr3b());
            o.put("gstr1", rupees(mr.gstr1()));
            o.put("gstr3b", rupees(mr.gstr3b()));
            o.put("diff", rupees(mr.diff()));
            o.put("ok", mr.diff().within(w.tolerance()));
            outward.add(o);
        }
        m.put("outward", outward);
        List<Object> itc = new ArrayList<>();
        for (Reconciler.ItcRow ir : r.itc()) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("month", ir.month().toString());
            o.put("gstr2b", rupees(ir.gstr2b()));
            o.put("gstr3b", rupees(ir.gstr3b()));
            o.put("diff", rupees(ir.diff()));
            o.put("ok", ir.diff().within(w.tolerance()));
            itc.add(o);
        }
        m.put("itc", itc);

        List<Object> inputs = new ArrayList<>();
        for (Input in : Input.values()) {
            if (!in.appliesTo(w.fy())) {
                continue;
            }
            Map<String, Object> im = new LinkedHashMap<>();
            im.put("code", in.name());
            im.put("form", in.form());
            im.put("ref", in.ref());
            im.put("label", in.label(w.fy()));
            im.put("shape", in.shape().name());
            im.put("sign", in.sign());
            im.put("amount", rupees(w.input(in)));
            inputs.add(im);
        }
        m.put("inputs", inputs);

        List<Object> tb = new ArrayList<>();
        for (TbAccount t : w.trialBalance()) {
            Map<String, Object> tm = new LinkedHashMap<>();
            tm.put("name", t.name());
            tm.put("debit", Money.format(t.debit()));
            tm.put("credit", Money.format(t.credit()));
            tm.put("role", t.role().name());
            tm.put("balance", Money.format(t.balance()));
            tb.add(tm);
        }
        m.put("trialBalance", tb);
        m.put("tbImbalance", Money.format(w.tbImbalance()));

        Map<String, Object> imported = new LinkedHashMap<>();
        for (Line.Form f : Line.Form.values()) {
            int n = 0;
            for (YearMonth mo : w.months()) {
                if (w.hasMonth(f, mo)) {
                    n++;
                }
            }
            imported.put(f.name(), n);
        }
        m.put("imported", imported);
        return m;
    }

    static Map<String, Object> sheet(Sheet s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", s.title());
        List<Object> tables = new ArrayList<>();
        s.tables().forEach((number, heading) -> {
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("number", number);
            t.put("heading", heading);
            List<Object> rows = new ArrayList<>();
            for (Sheet.Row r : s.rows()) {
                if (!r.table().equals(number)) {
                    continue;
                }
                Map<String, Object> rm = rupees(r.amount());
                rm.put("ref", r.ref());
                rm.put("label", r.label());
                rm.put("columns", r.columns().name());
                rm.put("source", r.source());
                rm.put("total", r.total());
                rows.add(rm);
            }
            t.put("rows", rows);
            tables.add(t);
        });
        m.put("tables", tables);
        return m;
    }

    /** Every computed row of both forms, then the differences, for a spreadsheet. */
    static String exportCsv(Workbook w) {
        Reconciler.Result r = Reconciler.run(w);
        StringBuilder b = new StringBuilder("form,table,row,description,value,igst,cgst,sgst,cess,source\n");
        for (Sheet s : new Sheet[] {r.gstr9(), r.gstr9c()}) {
            String form = s == r.gstr9() ? "GSTR-9" : "GSTR-9C";
            for (Sheet.Row row : s.rows()) {
                Amount a = row.amount();
                b.append(form).append(',').append(row.table()).append(',').append(csv(row.ref())).append(',').append(csv(row.label()))
                        .append(',').append(Money.plain(a.value())).append(',').append(Money.plain(a.igst())).append(',')
                        .append(Money.plain(a.cgst())).append(',').append(Money.plain(a.sgst())).append(',').append(Money.plain(a.cess()))
                        .append(',').append(csv(row.source())).append('\n');
            }
        }
        b.append('\n').append("form layout used from FY,source,what it changes\n").append(w.layout().firstYear()).append(',')
                .append(csv(w.layout().source())).append(',').append(csv(w.layout().note())).append('\n');
        b.append('\n').append("severity,ref,difference,value,igst,cgst,sgst,cess,explanation\n");
        for (Difference d : r.differences()) {
            Amount a = d.amount();
            b.append(d.severity()).append(',').append(csv(d.ref())).append(',').append(csv(d.title())).append(',')
                    .append(Money.plain(a.value())).append(',').append(Money.plain(a.igst())).append(',').append(Money.plain(a.cgst()))
                    .append(',').append(Money.plain(a.sgst())).append(',').append(Money.plain(a.cess())).append(',')
                    .append(csv(d.detail())).append('\n');
        }
        return b.toString();
    }

    /** Quotes a CSV field, and defuses a leading = + - @ so a spreadsheet will not run it as a formula. */
    static String csv(String s) {
        String v = s == null ? "" : s;
        if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }

    // ---------- reading request bodies and the data file ----------

    @SuppressWarnings("unchecked")
    static Map<String, Object> asMap(Object o) {
        if (o instanceof Map<?, ?> m) {
            return (Map<String, Object>) m;
        }
        throw new IllegalArgumentException("expected an object");
    }

    static List<Object> list(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) {
            return new ArrayList<>();
        }
        if (v instanceof List<?> l) {
            return new ArrayList<>(l);
        }
        throw new IllegalArgumentException(k + " must be a list");
    }

    static String str(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) {
            return "";
        }
        if (v instanceof String s) {
            return s;
        }
        if (v instanceof BigDecimal || v instanceof Boolean) {
            return v.toString();
        }
        throw new IllegalArgumentException(k + " must be text");
    }

    static int integer(Map<String, Object> m, String k, int fallback) {
        long v = lng(m, k, fallback);
        if (v > Integer.MAX_VALUE || v < Integer.MIN_VALUE) {
            throw new IllegalArgumentException(k + " is out of range");
        }
        return (int) v;
    }

    static long lng(Map<String, Object> m, String k, long fallback) {
        Object v = m.get(k);
        if (v == null || (v instanceof String s && s.isBlank())) {
            return fallback;
        }
        try {
            if (v instanceof BigDecimal d) {
                return d.longValueExact();
            }
            if (v instanceof String s) {
                return Long.parseLong(s.trim());
            }
        } catch (ArithmeticException | NumberFormatException e) {
            // fall through to the error below
        }
        throw new IllegalArgumentException(k + " must be a whole number");
    }
}
