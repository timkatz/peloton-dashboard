package dev.local.workoutdash;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parse a single foreground screen. Only display strings with explicit units leave this class. */
final class JustRunDisplay {
    private static final Pattern EXCLUDED = Pattern.compile(
        "\\b(avg|average|peak|max|maximum|best|target|goal|preset|recommended|lap|split|previous|estimate|estimated|range)\\b");
    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,4}(?:[.,][0-9]{1,2})?");
    private static final String FIELD = "(?:current )?(speed|incline|distance)";
    private static final String UNIT = "(mph|miles per hour|km/h|kph|kilometers per hour|%|percent|mi|miles?|km|kilometers?)";
    private static final Pattern LABEL = Pattern.compile(FIELD + "(?: (?:\\(" + UNIT + "\\)|" + UNIT + "))?:?");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern VALUE = Pattern.compile(FIELD + "[: ]+(" + NUMBER + ") *" + UNIT);
    private static final Pattern PRINTED = Pattern.compile("(" + NUMBER + ")(?: *" + UNIT + ")?");
    // Peloton's instant metrics formatter can append the unit and a comma
    // after an incline label that already includes (%). Match the whole
    // description so a following average or second number cannot be lost.
    private static final Pattern SPOKEN_GRADE = Pattern.compile(
        "current incline [(]%[)] (" + NUMBER + ")(?: ?%,?| ,)?");
    private static final Pattern SPOKEN_SPEED = Pattern.compile(
        "current speed (" + NUMBER + ") (mph|km/h),");
    private static final Pattern UNIT_FIRST = Pattern.compile(
        FIELD + " (?:\\(" + UNIT + "\\)|" + UNIT + ")[: ]+(" + NUMBER + ")");
    private static final Pattern METRIC = Pattern.compile("\\b(speed|incline|distance)\\b");
    private static final Pattern TILE = Pattern.compile(
        "com[.]peloton[.]activity:id/all_collapsed_(speed|incline)(_label|_unit)?");

    final String speed, incline, distance;

    private JustRunDisplay(String speed, String incline, String distance) {
        this.speed = speed;
        this.incline = incline;
        this.distance = distance;
    }

    /** Transient tree of visible nodes, used only during one read. */
    static final class Node {
        final String text;
        final String tile;
        final List<Node> children = new ArrayList<>();

        Node(CharSequence label, CharSequence description) {
            this(label, description, null);
        }

        Node(CharSequence label, CharSequence description, String viewId) {
            Matcher id = TILE.matcher(viewId == null ? "" : viewId);
            tile = id.matches() ? id.group(1) + (id.group(2) == null ? "" : id.group(2)) : null;
            String a = normalize(label), b = normalize(description);
            if (a.isEmpty() || a.equals(b)) text = b;
            else if (b.isEmpty()) text = a;
            else text = combine(a, b);
        }

        // The TextView's text may be just the printed number (with or without
        // its unit). Only reconcile it with a description on this exact node.
        private static String combine(String printed, String description) {
            Matcher value = PRINTED.matcher(printed);
            if (value.matches()) {
                String unit = value.group(2);
                Matcher label = LABEL.matcher(description);
                if (label.matches()) {
                    String namedUnit = label.group(2) != null ? label.group(2) : label.group(3);
                    if (namedUnit == null) return description + " " + printed;
                    if (unit == null || unit.equals(namedUnit)) return description + " " + value.group(1);
                }
                Matcher spoken = VALUE.matcher(description);
                if (spoken.matches() && (unit == null || unit.equals(spoken.group(3)))
                        && Double.parseDouble(value.group(1).replace(',', '.'))
                            == Double.parseDouble(spoken.group(2).replace(',', '.'))) return description;
            }
            return printed + " " + description;
        }

        private static String normalize(CharSequence value) {
            if (value == null) return "";
            if (value.length() > 128) return "unrecognized";
            String text = SPACES.matcher(value.toString().toLowerCase(Locale.ROOT)
                .replace('\u00a0', ' ').trim()).replaceAll(" ");
            Matcher grade = SPOKEN_GRADE.matcher(text);
            if (grade.matches()) return "current incline " + grade.group(1) + "%";
            if (SPOKEN_SPEED.matcher(text).matches()) return text.substring(0, text.length() - 1);
            return text;
        }

        boolean mentions(String field) {
            Matcher m = METRIC.matcher(text);
            while (m.find()) if (m.group(1).equals(field)) return true;
            for (Node child : children) if (child.mentions(field)) return true;
            return false;
        }
    }

    static JustRunDisplay parse(Node root) {
        Collector c = new Collector();
        c.scan(root);
        if (c.ambiguous || (c.speed == null && c.incline == null)) return null;
        // A lone speed label also occurs in pace setup. Require a second
        // independent metric on the same screen, never an earlier snapshot.
        if (c.distance == null && (c.speed == null || c.incline == null)) return null;
        // A partial match is only allowed when the other field is absent
        // entirely, including excluded subtrees such as pace targets.
        if (c.speed == null && root.mentions("speed") || c.incline == null && root.mentions("incline")) return null;
        if (c.distance != null && c.speed != null &&
                c.speed.endsWith("mph") != c.distance.endsWith("mi")) return null;
        return new JustRunDisplay(c.speed, c.incline, c.distance);
    }

    private static final class Collector {
        String speed, incline, distance;
        boolean ambiguous;

        void scan(Node node) {
            if (EXCLUDED.matcher(node.text).find()) return;
            boolean tiles = false;
            for (Node child : node.children) {
                if (child.children.isEmpty() && EXCLUDED.matcher(child.text).find()) return;
                if (child.tile != null) tiles = true;
            }
            // The collapsed strip has interleaved siblings. Never fall back to
            // positional matching for any identified part of a metric.
            if (tiles) {
                if (!node.text.isEmpty() && METRIC.matcher(node.text).find()) ambiguous = true;
                readTile(node, "speed");
                readTile(node, "incline");
                for (Node child : node.children) if (child.tile == null) scan(child);
                return;
            }
            // Only combine a label with its own direct children or direct siblings.
            // Never pair by coordinates or across separate branches of the screen.
            boolean label = LABEL.matcher(node.text).matches();
            if ((label || node.text.isEmpty()) && node.children.size() >= (label ? 1 : 2)
                    && node.children.size() <= 4) {
                StringBuilder row = new StringBuilder(node.text);
                for (Node child : node.children) {
                    if (!child.children.isEmpty()) { row.setLength(0); break; }
                    if (row.length() > 0) row.append(' ');
                    row.append(child.text);
                }
                if (accept(row.toString())) return;
            }
            // A malformed card is not the same as an absent card.
            if (!accept(node.text) && METRIC.matcher(node.text).find() && !label) ambiguous = true;
            for (Node child : node.children) scan(child);
        }

        private void readTile(Node parent, String field) {
            String label = null, value = null, unit = null;
            for (Node child : parent.children) {
                if (child.tile == null || !child.tile.startsWith(field)) continue;
                if (!child.children.isEmpty()) { ambiguous = true; return; }
                if (child.tile.equals(field) && value == null) value = child.text;
                else if (child.tile.equals(field + "_label") && label == null) label = child.text;
                else if (child.tile.equals(field + "_unit") && unit == null) unit = child.text;
                else { ambiguous = true; return; }
            }
            if (label == null && value == null && unit == null) return;
            if (!field.equals(label) || value == null || !NUMBER.matcher(value).matches()
                    || unit == null || !accept(field + " " + value + " " + unit)) ambiguous = true;
        }

        boolean accept(String text) {
            Matcher m = VALUE.matcher(text);
            String digits, unit;
            if (m.matches()) {
                digits = m.group(2);
                unit = m.group(3);
            } else {
                m = UNIT_FIRST.matcher(text);
                if (!m.matches()) return false;
                digits = m.group(4);
                unit = m.group(2) != null ? m.group(2) : m.group(3);
            }
            digits = digits.replace(',', '.');
            double value = Double.parseDouble(digits);
            switch (m.group(1)) {
                case "speed":
                    boolean mph = unit.equals("mph") || unit.equals("miles per hour");
                    if (!mph && !(unit.equals("km/h") || unit.equals("kph") || unit.equals("kilometers per hour"))) return false;
                    if (speed != null || value > (mph ? 20 : 33)) ambiguous = true;
                    speed = digits + (mph ? " mph" : " km/h");
                    break;
                case "incline":
                    if (!(unit.equals("%") || unit.equals("percent"))) return false;
                    if (incline != null || value > 25) ambiguous = true;
                    incline = digits + "%";
                    break;
                case "distance":
                    boolean miles = unit.equals("mi") || unit.equals("mile") || unit.equals("miles");
                    if (!miles && !(unit.equals("km") || unit.equals("kilometer") || unit.equals("kilometers"))) return false;
                    if (distance != null || value > (miles ? 1000 : 1610)) ambiguous = true;
                    distance = digits + (miles ? " mi" : " km");
                    break;
            }
            return true;
        }
    }
}
