package openmsme.gstr9.domain;

import java.time.Month;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads the two import files. Both are plain CSV, as a spreadsheet saves it
 * (quoted fields may hold commas, so "1,23,456.00" is fine).
 *
 * <p>Returns: {@code form,month,line,value,igst,cgst,sgst,cess} — one row per
 * return line per month. Several rows for the same form, month and line are
 * added together. An import replaces those month-and-line figures and leaves the
 * rest alone, so the same file can be imported again safely.
 *
 * <p>Trial balance: {@code account,debit,credit[,role]} — closing balances;
 * the role is guessed from the name when blank.
 *
 * <p>A file with any bad row is refused whole, with every error listed, so a
 * half-imported year never happens.
 */
public final class CsvImport {

    public record Report(int rows, int cells, List<String> errors) {
        public boolean ok() {
            return errors.isEmpty();
        }
    }

    private CsvImport() {
    }

    // ---------- returns ----------

    public static Report returns(Workbook w, String csv) {
        List<List<String>> rows = parse(csv);
        List<String> errors = new ArrayList<>();
        Map<Line, Map<YearMonth, Amount>> sums = new LinkedHashMap<>();
        int n = 0;
        for (int r = 0; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            if (blank(row) || (r == 0 && cell(row, 0).equalsIgnoreCase("form"))) {
                continue;
            }
            n++;
            try {
                Line.Form form = Line.Form.parse(cell(row, 0));
                YearMonth month = month(cell(row, 1));
                if (!w.fy().contains(month)) {
                    throw new IllegalArgumentException(month + " is outside " + w.fy()
                            + " (amendments made in the next year's returns are entered in the month they relate to)");
                }
                Line line = Line.parse(form, cell(row, 2));
                line.checkYear(w.fy());
                Amount a = line.check(new Amount(Money.parse(cell(row, 3)), Money.parse(cell(row, 4)), Money.parse(cell(row, 5)),
                        Money.parse(cell(row, 6)), Money.parse(cell(row, 7))));
                sums.computeIfAbsent(line, k -> new LinkedHashMap<>()).merge(month, a, Amount::plus);
            } catch (IllegalArgumentException | java.time.DateTimeException | ArithmeticException e) {
                errors.add("row " + (r + 1) + ": " + e.getMessage());
            }
        }
        if (n == 0 && errors.isEmpty()) {
            errors.add("no rows found: expected form,month,line,value,igst,cgst,sgst,cess");
        }
        if (!errors.isEmpty()) {
            return new Report(n, 0, errors);
        }
        int cells = 0;
        for (Map.Entry<Line, Map<YearMonth, Amount>> e : sums.entrySet()) {
            for (Map.Entry<YearMonth, Amount> m : e.getValue().entrySet()) {
                w.put(e.getKey(), m.getKey(), m.getValue());
                cells++;
            }
        }
        return new Report(n, cells, errors);
    }

    // ---------- trial balance ----------

    public static Report trialBalance(Workbook w, String csv) {
        List<List<String>> rows = parse(csv);
        List<String> errors = new ArrayList<>();
        Map<String, TbAccount> accounts = new LinkedHashMap<>();
        int n = 0;
        for (int r = 0; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            String first = cell(row, 0).toLowerCase(Locale.ROOT);
            if (blank(row) || (r == 0 && (first.equals("account") || first.equals("ledger") || first.equals("particulars")))) {
                continue;
            }
            n++;
            try {
                TbAccount a = new TbAccount(cell(row, 0), Money.parse(cell(row, 1)), Money.parse(cell(row, 2)), TbAccount.Role.parse(cell(row, 3)));
                if (accounts.containsKey(a.name())) {
                    throw new IllegalArgumentException("account \"" + a.name() + "\" appears twice");
                }
                accounts.put(a.name(), a);
            } catch (IllegalArgumentException e) {
                errors.add("row " + (r + 1) + ": " + e.getMessage());
            }
        }
        if (n == 0 && errors.isEmpty()) {
            errors.add("no rows found: expected account,debit,credit[,role]");
        }
        if (!errors.isEmpty()) {
            return new Report(n, 0, errors);
        }
        w.clearTrialBalance();
        accounts.values().forEach(w::putAccount);
        return new Report(n, accounts.size(), errors);
    }

    // ---------- helpers ----------

    /** 2025-04, 04-2025, 04/2025, Apr-2025, Apr 2025, April 2025, Apr-25. */
    static YearMonth month(String raw) {
        String s = raw.trim();
        java.util.regex.Matcher m;
        if ((m = java.util.regex.Pattern.compile("(\\d{4})[-/](\\d{1,2})").matcher(s)).matches()) {
            return YearMonth.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
        }
        if ((m = java.util.regex.Pattern.compile("(\\d{1,2})[-/](\\d{4})").matcher(s)).matches()) {
            return YearMonth.of(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
        }
        if ((m = java.util.regex.Pattern.compile("([A-Za-z]{3,9})[-/ ']*(\\d{2}|\\d{4})").matcher(s)).matches()) {
            String name = m.group(1).toUpperCase(Locale.ROOT);
            for (Month mo : Month.values()) {
                if (mo.name().startsWith(name.substring(0, 3)) && mo.name().startsWith(name)) {
                    int y = Integer.parseInt(m.group(2));
                    return YearMonth.of(m.group(2).length() == 2 ? 2000 + y : y, mo);
                }
            }
        }
        throw new IllegalArgumentException("month \"" + raw + "\" should look like 2025-04 or Apr-2025");
    }

    /** RFC 4180-style: commas, double-quoted fields with "" for a quote, CRLF or LF. */
    static List<List<String>> parse(String csv) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder f = new StringBuilder();
        boolean quoted = false;
        String s = csv == null ? "" : csv.startsWith("﻿") ? csv.substring(1) : csv;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < s.length() && s.charAt(i + 1) == '"') {
                    f.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    f.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                row.add(f.toString());
                f.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < s.length() && s.charAt(i + 1) == '\n') {
                    i++;
                }
                row.add(f.toString());
                f.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else {
                f.append(c);
            }
        }
        if (f.length() > 0 || !row.isEmpty()) {
            row.add(f.toString());
            rows.add(row);
        }
        return rows;
    }

    private static String cell(List<String> row, int i) {
        return i < row.size() ? row.get(i).trim() : "";
    }

    private static boolean blank(List<String> row) {
        return row.stream().allMatch(c -> c.isBlank());
    }
}
