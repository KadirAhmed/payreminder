package com.payremind.app;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns spreadsheet rows into payments. Columns are found by their header names
 * (e.g. "Name", "Amount", "Due date", "Frequency", "Type", "Remind days before", "Notes"),
 * in any order. Dates may be real Excel dates or text such as 15/12/2026 (day first).
 */
public final class ImportParser {

    private ImportParser() {}

    public static final class Row {
        public String name;
        public double amount;
        /** Name of a Category enum constant. */
        public String category;
        /** Name of a Frequency enum constant. */
        public String frequency;
        public long dueEpochDay;
        public int remindDays;
        public String notes;
    }

    public static final class Result {
        public final List<Row> rows = new ArrayList<>();
        public final List<String> problems = new ArrayList<>();
    }

    private static final int NAME = 0, AMOUNT = 1, DUE = 2, FREQ = 3, TYPE = 4, REMIND = 5, NOTES = 6;
    private static final int[] REMIND_OPTIONS = {0, 1, 2, 3, 5, 7, 10, 14};
    private static final LocalDate EXCEL_EPOCH = LocalDate.of(1899, 12, 30);

    public static Result parse(List<List<String>> sheet) {
        Result result = new Result();
        int headerRow = -1;
        int[] cols = null;

        for (int r = 0; r < Math.min(15, sheet.size()); r++) {
            int[] c = mapHeader(sheet.get(r));
            if (c[NAME] >= 0 && c[AMOUNT] >= 0 && c[DUE] >= 0) {
                headerRow = r;
                cols = c;
                break;
            }
        }
        if (cols == null) {
            // No recognisable header: assume Name, Amount, Due date, Frequency, Type, Remind, Notes.
            cols = new int[]{0, 1, 2, 3, 4, 5, 6};
            result.problems.add("No header row found, so columns were read as: Name, Amount, Due date, "
                    + "Frequency, Type, Remind days before, Notes.");
        }

        for (int r = headerRow + 1; r < sheet.size(); r++) {
            List<String> cells = sheet.get(r);
            if (isBlank(cells)) continue;
            int line = r + 1;
            String name = cell(cells, cols[NAME]).trim();
            String amountText = cell(cells, cols[AMOUNT]);
            String dueText = cell(cells, cols[DUE]);

            if (name.isEmpty()) {
                result.problems.add("Row " + line + ": no name, skipped.");
                continue;
            }
            Double amount = parseAmount(amountText);
            if (amount == null) {
                result.problems.add("Row " + line + " (" + name + "): amount \"" + amountText.trim()
                        + "\" isn't a number, skipped.");
                continue;
            }
            LocalDate due = parseDate(dueText);
            if (due == null) {
                result.problems.add("Row " + line + " (" + name + "): due date \"" + dueText.trim()
                        + "\" not recognised, skipped. Use a date like 15/12/2026.");
                continue;
            }

            Row row = new Row();
            row.name = name;
            row.amount = amount;
            row.dueEpochDay = due.toEpochDay();
            row.frequency = parseFrequency(cell(cells, cols[FREQ]));
            String typeText = cell(cells, cols[TYPE]);
            row.category = parseCategory(typeText.trim().isEmpty() ? name : typeText);
            row.remindDays = parseRemind(cell(cells, cols[REMIND]));
            row.notes = cell(cells, cols[NOTES]).trim();
            result.rows.add(row);
        }
        return result;
    }

    // ------------------------------------------------------------ header

    private static int[] mapHeader(List<String> cells) {
        int[] c = {-1, -1, -1, -1, -1, -1, -1};
        for (int i = 0; i < cells.size(); i++) {
            String h = cells.get(i).toLowerCase(Locale.ROOT).trim();
            if (h.isEmpty()) continue;
            int key;
            if (has(h, "remind", "notice", "alert", "days before", "notify")) key = REMIND;
            else if (has(h, "frequen", "repeat", "recur", "every", "period", "cycle", "how often")) key = FREQ;
            else if (has(h, "amount", "amt", "cost", "price", "value", "$", "sum")) key = AMOUNT;
            else if (has(h, "due", "date", "start", "next", "when")) key = DUE;
            else if (has(h, "type", "category", "kind")) key = TYPE;
            else if (has(h, "note", "comment", "ref", "detail", "lender", "provider", "account", "memo")) key = NOTES;
            else if (has(h, "name", "payment", "description", "item", "payee", "title", "bill", "what")) key = NAME;
            else continue;
            if (c[key] < 0) c[key] = i;
        }
        return c;
    }

    private static boolean has(String h, String... words) {
        for (String w : words) if (h.contains(w)) return true;
        return false;
    }

    // ------------------------------------------------------------ values

    static Double parseAmount(String s) {
        String t = s.replaceAll("[^0-9.\\-]", "");
        if (t.isEmpty() || t.equals("-") || t.equals(".")) return null;
        try {
            double v = Double.parseDouble(t);
            if (v < 0) v = -v;
            return Math.round(v * 100.0) / 100.0;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static final String[] DATE_PATTERNS = {
            "d/M/yyyy", "d/M/yy", "d-M-yyyy", "d.M.yyyy", "yyyy-M-d", "yyyy/M/d",
            "d MMM yyyy", "d-MMM-yyyy", "d-MMM-yy", "d MMMM yyyy", "MMM d yyyy", "MMMM d yyyy",
            "EEE d MMM yyyy", "EEEE d MMMM yyyy"
    };

    static LocalDate parseDate(String s) {
        String t = s.trim();
        if (t.isEmpty()) return null;
        // Excel stores dates as a number of days since 30 Dec 1899.
        if (t.matches("\\d+(\\.\\d+)?")) {
            double serial = Double.parseDouble(t);
            if (serial > 20000 && serial < 80000) return EXCEL_EPOCH.plusDays((long) Math.floor(serial));
            return null;
        }
        // ISO date-time from some exports, e.g. 2026-12-15T00:00:00
        if (t.matches("\\d{4}-\\d{1,2}-\\d{1,2}[T ].*")) t = t.substring(0, t.indexOf(t.contains("T") ? 'T' : ' '));
        t = t.replace(",", " ").replaceAll("(\\d)(st|nd|rd|th)\\b", "$1").replaceAll("\\s+", " ").trim();
        for (String p : DATE_PATTERNS) {
            try {
                DateTimeFormatter f = new DateTimeFormatterBuilder()
                        .parseCaseInsensitive().appendPattern(p).toFormatter(Locale.ENGLISH);
                LocalDate d = LocalDate.parse(t, f);
                if (p.endsWith("yy") && !p.endsWith("yyyy") && d.getYear() > 2099) d = d.minusYears(100);
                return d;
            } catch (Exception ignored) {
                // try next pattern
            }
        }
        return null;
    }

    static String parseFrequency(String s) {
        String t = s.toLowerCase(Locale.ROOT).trim();
        if (t.isEmpty()) return "MONTHLY";
        if (has(t, "fortnight", "2 week", "two week", "bi-week", "biweek", "every other week")) return "FORTNIGHTLY";
        if (has(t, "week")) return "WEEKLY";
        if (has(t, "quarter", "3 month", "three month")) return "QUARTERLY";
        if (has(t, "year", "annual", "12 month")) return "YEARLY";
        if (has(t, "month")) return "MONTHLY";
        if (has(t, "once", "one-off", "one off", "single", "one time", "onetime")) return "ONCE";
        return "MONTHLY";
    }

    static String parseCategory(String s) {
        String t = s.toLowerCase(Locale.ROOT);
        if (has(t, "insur", "cover", "policy")) return "INSURANCE";
        if (has(t, "mortgage", "rent", "lease")) return "RENT";
        if (has(t, "loan", "repay", "credit", "finance", "emi", "debt")) return "LOAN";
        if (has(t, "subscr", "netflix", "spotify", "stan", "disney", "membership", "gym")) return "SUBSCRIPTION";
        if (has(t, "bill", "util", "electric", "power", "water", "gas", "phone", "mobile", "internet",
                "rates", "rego", "registration")) return "BILL";
        return "OTHER";
    }

    static int parseRemind(String s) {
        Matcher m = Pattern.compile("\\d+").matcher(s);
        if (!m.find()) return 2;
        int days;
        try {
            days = Integer.parseInt(m.group());
        } catch (NumberFormatException e) {
            return 2;
        }
        if (s.toLowerCase(Locale.ROOT).contains("week")) days *= 7;
        int best = REMIND_OPTIONS[0];
        for (int o : REMIND_OPTIONS) {
            if (Math.abs(o - days) < Math.abs(best - days)) best = o;
        }
        return best;
    }

    // ------------------------------------------------------------ helpers

    private static String cell(List<String> cells, int i) {
        if (i < 0 || i >= cells.size()) return "";
        String v = cells.get(i);
        return v == null ? "" : v;
    }

    private static boolean isBlank(List<String> cells) {
        for (String c : cells) if (c != null && !c.trim().isEmpty()) return false;
        return true;
    }
}
