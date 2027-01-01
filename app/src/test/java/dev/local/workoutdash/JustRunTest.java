package dev.local.workoutdash;

import static dev.local.workoutdash.JustRunDisplay.Node;
import static dev.local.workoutdash.JustRunSession.ACTIVITY;
import static dev.local.workoutdash.JustRunSession.PACKAGE;

/** Synthetic screens and events only. Run with assertions enabled. */
public final class JustRunTest {
    static Node node(String label, Node... children) {
        Node n = new Node(label, null);
        for (Node child : children) n.children.add(child);
        return n;
    }

    static JustRunDisplay parse(Node... cards) {
        return JustRunDisplay.parse(node("", cards));
    }

    static Node tile(String id, String text) {
        return new Node(text, null, PACKAGE + ":id/all_collapsed_" + id);
    }

    public static void main(String[] args) {
        Node incline = node("Incline 2.5%");
        Node distance = node("Distance 0.25 mi");
        Node speed = node("Speed: 4.0 mph");
        JustRunDisplay first = parse(speed, incline, distance);
        assert first != null && first.speed.equals("4.0 mph") && first.incline.equals("2.5%");
        assert first.distance.equals("0.25 mi");
        JustRunDisplay pair = parse(speed, incline);
        assert pair != null && pair.speed.equals("4.0 mph") && pair.incline.equals("2.5%") && pair.distance == null;
        assert parse(speed) == null && parse(incline) == null;
        JustRunDisplay speedOnly = parse(speed, distance);
        assert speedOnly != null && speedOnly.speed.equals("4.0 mph") && speedOnly.incline == null;
        JustRunDisplay gradeOnly = parse(incline, distance);
        assert gradeOnly != null && gradeOnly.incline.equals("2.5%") && gradeOnly.speed == null;
        assert parse(distance) == null;
        assert parse(speed, node("Distance 1 km")) == null;
        assert parse(speed, speed, distance) == null;
        assert parse(node("Incline 2 mph"), speed, distance) == null;
        assert parse(node("Target Speed 5 mph"), distance) == null;
        assert parse(node("Speed (mph)", node("4.0")), node("", node("Incline"), node("%"), node("2.5")))
            .incline.equals("2.5%");
        assert parse(node("Speed km/h: 5,5"), incline, node("Distance (km) 1")).speed.equals("5.5 km/h");
        assert parse(node("Speed (%) 3"), incline) == null;
        assert parse(node("Target Speed (mph) 4"), incline) == null;
        assert parse(node("Speed (mph) 3 to 4"), incline) == null;
        assert parse(speed, incline, node("Distance (km) 1")) == null;
        assert parse(speed, incline, node("Speed mph 4")) == null;
        assert parse(node("Speed:", node("0"), node("mph")), incline, distance).speed.equals("0 mph");
        assert parse(node("Target speed", node("3 mph")), incline, distance) == null;

        JustRunDisplay metric = parse(
            new Node("3,5", "Current Speed: 3,5 kilometers per hour"),
            node("", node("INCLINE"), node("0"), node("percent")),
            node("", node("Distance"), node("1,23 km")));
        assert metric != null && metric.speed.equals("3.5 km/h") && metric.distance.equals("1.23 km");
        assert metric.incline.equals("0%");
        assert parse(new Node("5", "Current Speed: 4 miles per hour"), incline, distance) == null;
        Node spokenSpeed = new Node("4.0", "current speed 4.0 mph,");
        Node spokenGrade = new Node("6.0", "current incline (%) 6.0 %,");
        JustRunDisplay spoken = parse(spokenSpeed, spokenGrade);
        assert spoken != null && spoken.speed.equals("4.0 mph") && spoken.incline.equals("6.0%");
        // One Android node may expose its printed value and a separate accessible label.
        JustRunDisplay described = parse(new Node("4.0 mph", "Speed"), new Node("6", "Incline (%)"));
        assert described != null && described.speed.equals("4.0 mph") && described.incline.equals("6%");
        JustRunDisplay repeated = parse(new Node("4 mph", "current speed 4.0 mph,"),
            new Node("6.0%", "current incline (%) 6 %,"));
        assert repeated != null && repeated.speed.equals("4.0 mph") && repeated.incline.equals("6%");
        assert parse(new Node("4.5 mph", "current speed 4.0 mph,"), incline) == null;
        assert parse(new Node("4 km/h", "current speed 4 mph,"), incline) == null;
        assert parse(new Node("4", "Speed"), incline) == null;
        assert parse(new Node("4 mph", "Target Speed"), incline) == null;
        assert parse(new Node("4 mph", "Current Speed (km/h)"), incline) == null;
        assert parse(new Node("4.0 mph", "Speed"), new Node("6%", "current incline (%) 5 %,")) == null;
        assert parse(node("current speed 5,5 km/h,"), node("current incline (%) 3,5 ,"))
            .incline.equals("3.5%");
        assert parse(spokenSpeed, new Node("5.0", "current incline (%) 6.0 %,")) == null;
        assert parse(spokenSpeed, node("current incline (%) 6.0 mph,")) == null;
        assert parse(spokenSpeed, node("current incline (%) 6.0 %, 7.0")) == null;
        assert parse(node("current speed 4.0 mph, average 3.0 mph,"), spokenGrade) == null;
        assert parse(node("current speed 4.0 , km/h 6.4"), spokenGrade) == null;
        assert parse(node("current speed 4.0,"), spokenGrade) == null;
        assert parse(spokenSpeed, spokenGrade, node("Incline 7%")) == null;
        assert parse(speed, incline, node("Distance 1 km")) == null;
        assert parse(speed, incline, node("Distance estimate 1 mi")) == null;
        assert parse(speed, incline, node("Distance 1:02 mi")) == null;
        assert parse(speed, node("Incline 2"), distance) == null;
        assert parse(speed, node("Incline 100%"), distance) == null;
        assert parse(speed, incline, distance, node("Speed 5 mph")) == null;
        assert parse(node("Target speed 5 mph"), incline, distance) == null;
        assert parse(node("Target", speed), incline, distance) == null;
        assert parse(node("", node("Avg"), speed), incline, distance) == null;
        assert parse(node("", node("Speed")), node("", node("4 mph")), incline, distance) == null;
        assert parse(node("Speed 3 mph to 5 mph"), incline, distance) == null;
        assert parse(node("Speed 3 mph"), incline, node("Distance 0 mi")) != null;

        Node sLabel = tile("speed_label", "SPEED"), sValue = tile("speed", "4.0"), sUnit = tile("speed_unit", "mph");
        Node iLabel = tile("incline_label", "Incline"), iValue = tile("incline", "3,5"), iUnit = tile("incline_unit", "%");
        JustRunDisplay strip = parse(iValue, sLabel, node("42"), iUnit, sUnit, iLabel, sValue);
        assert strip.speed.equals("4.0 mph") && strip.incline.equals("3.5%") && strip.distance == null;
        assert parse(sLabel, sValue, sUnit, iLabel, iValue, iUnit, speed) == null;
        assert parse(sLabel, sValue, sUnit, sUnit, incline) == null;
        assert parse(sLabel, sValue, tile("speed_unit", "%"), incline) == null;
        assert parse(sLabel, sValue, node("mph"), incline) == null;
        assert parse(sLabel, new Node("4", null, "other:id/all_collapsed_speed"), sUnit, incline) == null;
        assert parse(tile("speed_label", "Incline"), sValue, sUnit, incline) == null;
        assert parse(node("Target", sLabel, sValue, sUnit), incline, distance) == null;
        assert parse(node("", sLabel, sValue), node("", sUnit, incline), distance) == null;
        assert parse(sLabel, sValue, sUnit, iLabel, iValue, distance) == null;

        JustRunSession s = new JustRunSession();
        s.optIn(true);
        assert !s.enabled();
        s.connection(true);
        s.optIn(true);
        assert !s.enabled();
        s.timer(11, true);
        assert !s.enabled();
        s.optIn(true);
        s.windowChanged("other", ACTIVITY, 15);
        assert !s.accepts(PACKAGE, 15);
        s.windowChanged(PACKAGE, "LoginActivity", 15);
        assert !s.accepts(PACKAGE, 15);
        s.windowChanged(PACKAGE, ACTIVITY, -1);
        assert !s.sawWorkout() && !s.matched();
        s.windowChanged(PACKAGE, ACTIVITY, 15);
        assert s.sawWorkout() && !s.matched();
        assert s.accepts(PACKAGE, 15);
        assert !s.announce(16, "Safety Key Pulled", 1);
        assert !s.announce(15, "Safety Key Pulled during setup", 1);
        assert !s.announce(15, "Incline:6.0%", 1);
        assert !s.announce(15, "Speed:3.0 miles per hour", 1);
        assert s.keyNotice(1) == null;
        assert s.announce(15, "Safety Key Pulled", 10);
        assert s.keyNotice(11).equals("removal") && !s.matched();
        assert !s.accepts(PACKAGE, 16) && !s.accepts("other", 15);
        s.update(16, first, 0);
        assert s.latest(0) == null && !s.matched();
        s.update(15, first, 100);
        assert s.matched();
        s.windowChanged(PACKAGE, "BrowseActivity", 15);
        s.update(15, metric, 1000);
        assert s.latest(2100) == first && s.ageSeconds(2100) == 2;
        s.windowChanged(PACKAGE, ACTIVITY, 15);
        s.update(15, pair, 2200);
        assert s.latest(2201).distance == null; // never copy mileage from the previous screen
        s.timer(11, true); // lap
        assert s.keyNotice(60009).equals("removal");
        assert s.keyNotice(60010) == null;
        assert s.enabled() && s.latest(62199) == pair;
        assert s.latest(62200) == null && s.matched();
        s.windowChanged(PACKAGE, ACTIVITY, 19);
        s.update(19, first, 62500);
        s.timer(11, false);
        assert !s.sawWorkout() && !s.matched();
        assert !s.enabled() && s.latest(62501) == null;
        s.timer(11, true);
        assert !s.enabled();
        s.optIn(true);
        assert !s.accepts(PACKAGE, 19);
        s.windowChanged(PACKAGE, ACTIVITY, 19);
        s.update(19, first, 63000);
        s.connection(false);
        assert !s.connected() && !s.enabled() && s.latest(63001) == null;
        s.connection(true);
        s.optIn(true);
        s.timer(12, true);
        assert !s.enabled();
        s.optIn(true);
        s.timer(0, false);
        assert !s.enabled();
    }
}
