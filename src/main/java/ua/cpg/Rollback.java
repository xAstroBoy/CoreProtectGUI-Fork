package ua.cpg;

import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;

public final class Rollback {
    private static final long BEFORE_SECONDS = 2L;
    private static final long AFTER_SECONDS = 3L;
    private static final int RADIUS = 2;

    private Rollback() {
    }

    public static String action(LogEntry entry) {
        return switch (entry.verb()) {
            case "placed" -> "+block";
            case "broke" -> "-block";
            case "added" -> "+container";
            case "removed" -> "-container";
            case "dropped", "threw", "deposited" -> "-inventory";
            case "picked up", "withdrew" -> "+inventory";
            case "killed" -> "kill";
            default -> null;
        };
    }

    public static boolean possible(Row row) {
        return row.hasExactTime() && action(row.entry()) != null && offsetAgrees(row);
    }

    public static boolean waitsForOffset(Row row) {
        return row.hasExactTime() && action(row.entry()) != null && ServerOffset.impliedMinutes(row) != null && !offsetAgrees(row);
    }

    static boolean offsetAgrees(Row row) {
        Integer implied = ServerOffset.impliedMinutes(row);
        if (implied == null) {
            return false;
        }

        long unitSeconds = (long)(row.entry().secondsAgo() / Math.max(1.0, row.entry().amount()));
        long tolerance = 15L + unitSeconds / 200L / 60L;
        int used = ServerOffset.stampOffsetMinutes(row.exactTime(), Config.get().serverUtcOffsetMinutes);
        return Math.abs(implied - used) <= tolerance;
    }

    public static String command(Row row) {
        return command(row, "rollback", RADIUS, false);
    }

    public static String restoreCommand(Row row) {
        return command(row, "restore", RADIUS, false);
    }

    public static String previewCommand(Row row, int radius) {
        return command(row, "rollback", radius, true);
    }

    public static String command(Row row, int radius) {
        return command(row, "rollback", radius, false);
    }

    public static String restoreCommand(Row row, int radius) {
        return command(row, "restore", radius, false);
    }

    public static String broadCommand(Row row, String verb, String time, String radius, boolean preview) {
        String actor = row.entry().actor();
        if (actor == null || actor.isBlank()) {
            return null;
        }
        String timeArg = (time == null || time.isBlank()) ? "1h" : time.strip();
        String radiusArg = (radius == null || radius.isBlank()) ? "100" : radius.strip();
        return "co " + verb + " u:" + actor + " t:" + timeArg + " r:" + radiusArg + (preview ? " #preview" : "");
    }

    public static String broadCommand(Row row, String verb, String time, int radius, boolean preview) {
        return broadCommand(row, verb, time, String.valueOf(radius), preview);
    }

    public static String cleanAgeDuration(Row row) {
        long secondsAgo;
        if (row.hasExactTime() && offsetAgrees(row)) {
            secondsAgo = Math.max(0L, Duration.between(row.timestamp().atZone(ZoneId.systemDefault()), ZonedDateTime.now()).toSeconds());
        } else {
            secondsAgo = Math.max(0L, (long)Math.ceil(row.entry().secondsAgo()));
        }
        if (secondsAgo <= 600L) return "10m";
        if (secondsAgo <= 1800L) return "30m";
        if (secondsAgo <= 3600L) return "1h";
        if (secondsAgo <= 21600L) return "6h";
        if (secondsAgo <= 86400L) return "1d";
        if (secondsAgo <= 259200L) return "3d";
        if (secondsAgo <= 604800L) return "7d";
        return ((secondsAgo + 86399L) / 86400L) + "d";
    }

    public static String broadCommand(Row row, String verb, int radius, boolean preview) {
        return broadCommand(row, verb, cleanAgeDuration(row), radius, preview);
    }

    private static String command(Row row, String verb, int radius, boolean preview) {
        String action = action(row.entry());
        if (action != null && row.hasExactTime() && offsetAgrees(row)) {
            long secondsAgo = Math.max(0L, Duration.between(row.timestamp().atZone(ZoneId.systemDefault()), ZonedDateTime.now()).toSeconds());
            long from = Math.max(0L, secondsAgo - 2L);
            long to = secondsAgo + 3L;
            return "co " + verb + " u:" + row.entry().actor() + " t:" + from + "s-" + to + "s r:" + radius + " a:" + action + (preview ? " #preview" : "");
        } else {
            return null;
        }
    }

    public static Rollback.Effect effect(LogEntry entry) {
        String action = action(entry);
        if (action == null) {
            return null;
        }

        return switch (action) {
            case "-inventory" -> Rollback.Effect.GIVES_TO_PLAYER;
            case "+inventory" -> Rollback.Effect.TAKES_FROM_PLAYER;
            case "-container" -> Rollback.Effect.REFILLS_CONTAINER;
            default -> Rollback.Effect.CHANGES_WORLD;
        };
    }

    public enum Effect {
        GIVES_TO_PLAYER,
        TAKES_FROM_PLAYER,
        REFILLS_CONTAINER,
        CHANGES_WORLD;
    }
}
