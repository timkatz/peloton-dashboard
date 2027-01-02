package dev.local.workoutdash;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

/** Deterministic, test-only recorder replay. No Android runtime or wall clock. */
public final class TreadSimulator {
    private final TreadStats stats = new TreadStats();
    private long now = -1, session;
    private boolean running, finished;

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("invalid time, event, fields or timer transition");
    }

    String step(String line) {
        String[] fields = line.trim().split("\\s+");
        require(fields.length >= 2);
        long time = Long.parseLong(fields[0]);
        require(time >= 0 && time >= now);
        String event = fields[1];
        require(fields.length == (event.equals("sample") ? 6 : 2));
        // Key state belongs to this synthetic frame only. The metrics feed has no key.
        String key = "unknown";
        switch (event) {
            case "watch" -> {
                require(session == 0 && !running);
                stats.watchMovement(true, time);
            }
            case "claim" -> {
                require(session == 0 && stats.claimMovement(1));
                session = 1;
                running = true;
            }
            case "begin", "restore", "auto" -> {
                require(session == 0 || finished);
                running = true;
                finished = false;
                if (event.equals("auto")) stats.recordAutomatic(++session, true, 0, false, time);
                else stats.record(++session, true, event.equals("restore"), time);
            }
            case "pause", "resume", "finish" -> {
                require(session > 0 && !finished);
                boolean resume = event.equals("resume");
                finished = event.equals("finish");
                require(finished || running != resume);
                running = resume;
                stats.record(session, running, false, time);
            }
            case "sample" -> {
                key = fields[5];
                require(key.equals("in") || key.equals("out") || key.equals("unknown"));
                Map<String,Object> packet = new HashMap<>();
                // Deliberately different setpoints catch any accidental use of targets.
                if (!fields[2].equals("-"))
                    packet.put("targetSpeed", Map.of("current", Double.parseDouble(fields[2]), "target", 12));
                if (!fields[3].equals("-"))
                    packet.put("targetIncline", Map.of("current", Double.parseDouble(fields[3]), "target", 10));
                if (!fields[4].equals("-")) packet.put("distance", Double.parseDouble(fields[4]));
                stats.sample(packet, time);
            }
            case "disconnect" -> stats.disconnected();
            case "tick" -> { /* Let the recorder expire old readings. */ }
            default -> throw new IllegalArgumentException("unknown event");
        }
        now = time;
        return "{\"simulation\":true,\"ms\":" + now + ",\"event\":\"" + event
            + "\",\"timerRunning\":" + running + ",\"syntheticKey\":\"" + key
            + "\",\"readings\":" + stats.snapshot(now) + "}";
    }

    public static void main(String[] args) throws Exception {
        TreadSimulator replay = new TreadSimulator();
        if (args.length == 1 && args[0].equals("--prism")) {
            int index = 0;
            System.out.println(replay.step("0 begin"));
            while (true) {
                byte[] bytes = System.in.readNBytes(PrismFrame.SIZE);
                if (bytes.length == 0 && index > 0) return;
                PrismFrame frame = PrismFrame.decode(bytes);
                if (frame == null) {
                    System.err.println("Invalid synthetic Prism frame " + (index + 1));
                    System.exit(2);
                }
                System.out.println(replay.step((++index * 100L) + " sample " +
                    frame.mph() + " " + frame.grade() + " - unknown"));
            }
        }
        BufferedReader input = new BufferedReader(new InputStreamReader(System.in));
        int row = 0;
        for (String line; (line = input.readLine()) != null;) {
            row++;
            if (line.isBlank() || line.stripLeading().startsWith("#")) continue;
            try {
                System.out.println(replay.step(line));
            } catch (IllegalArgumentException e) {
                System.err.println("Invalid synthetic event on line " + row);
                System.exit(2);
            }
        }
    }
}
