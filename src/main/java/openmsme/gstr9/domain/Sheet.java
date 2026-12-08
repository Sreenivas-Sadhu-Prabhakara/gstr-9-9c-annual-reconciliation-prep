package openmsme.gstr9.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A computed form, row by row in the form's own order: each row has its table
 * reference ("4B", "5N", "12F"), the label, the amount, which columns it uses,
 * and where the figure came from.
 */
public final class Sheet {

    public record Row(String table, String ref, String label, Amount amount, Line.Kind columns, String source, boolean total) {
    }

    private final String title;
    private final Map<String, Row> rows = new LinkedHashMap<>();
    private final Map<String, String> tables = new LinkedHashMap<>();

    Sheet(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }

    void table(String number, String heading) {
        tables.put(number, heading);
    }

    Amount add(String table, String ref, String label, Amount amount, Line.Kind columns, String source) {
        return put(table, ref, label, amount, columns, source, false);
    }

    Amount total(String table, String ref, String label, Amount amount, Line.Kind columns, String source) {
        return put(table, ref, label, amount, columns, source, true);
    }

    private Amount put(String table, String ref, String label, Amount amount, Line.Kind columns, String source, boolean total) {
        Amount kept = columns == Line.Kind.VALUE ? amount.valueOnly() : columns == Line.Kind.TAX ? amount.taxOnly() : amount;
        if (rows.containsKey(ref)) {
            throw new IllegalStateException("row " + ref + " added twice");
        }
        rows.put(ref, new Row(table, ref, label, kept, columns, source, total));
        return kept;
    }

    public Amount get(String ref) {
        Row r = rows.get(ref);
        if (r == null) {
            throw new IllegalArgumentException("no row " + ref + " in " + title);
        }
        return r.amount();
    }

    public List<Row> rows() {
        return new ArrayList<>(rows.values());
    }

    /** Table number to heading, in order. */
    public Map<String, String> tables() {
        return new LinkedHashMap<>(tables);
    }
}
