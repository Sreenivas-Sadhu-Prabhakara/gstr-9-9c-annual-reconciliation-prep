package openmsme.gstr9.domain;

import java.util.ArrayList;
import java.util.List;

/** All the workbooks in one data file — typically one per client GSTIN per year. */
public final class Book {

    private final List<Workbook> workbooks = new ArrayList<>();
    private int nextId = 1;

    public Workbook create(String gstin, String legalName, FinancialYear fy) {
        for (Workbook w : workbooks) {
            if (w.gstin().equalsIgnoreCase(gstin == null ? "" : gstin.trim()) && w.fy().equals(fy)) {
                throw new IllegalStateException("a workbook for " + w.gstin() + " " + fy + " already exists (" + w.id() + ")");
            }
        }
        Workbook w = new Workbook("W" + nextId, gstin, legalName, fy);
        nextId++;
        workbooks.add(w);
        return w;
    }

    public Workbook get(String id) {
        for (Workbook w : workbooks) {
            if (w.id().equals(id)) {
                return w;
            }
        }
        throw new IllegalArgumentException("no workbook " + id);
    }

    public void delete(String id) {
        workbooks.remove(get(id));
    }

    public List<Workbook> workbooks() {
        return List.copyOf(workbooks);
    }

    public int nextId() {
        return nextId;
    }

    /** For loading from the data file. */
    public void restore(List<Workbook> loaded, int next) {
        workbooks.clear();
        workbooks.addAll(loaded);
        int max = 0;
        for (Workbook w : loaded) {
            try {
                max = Math.max(max, Integer.parseInt(w.id().substring(1)));
            } catch (NumberFormatException | StringIndexOutOfBoundsException e) {
                // a hand-edited id; the counter below still moves past the numeric ones
            }
        }
        nextId = Math.max(next, max + 1);
    }
}
