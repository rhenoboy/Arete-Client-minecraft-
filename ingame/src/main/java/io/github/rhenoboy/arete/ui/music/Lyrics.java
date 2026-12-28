package io.github.rhenoboy.arete.ui.music;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The words of a song with the moment of every line. Times in milliseconds. */
public record Lyrics(List<Line> lines) {
    private static final Pattern TIME = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
    /** A line without an end does not stay forever. */
    private static final long LONGEST = 12_000;

    public record Line(String text, long from, long to) {
    }

    /** Reads the LRC format: `[01:23.45] the words`. Null when no line has a time. */
    public static Lyrics parse(String file) {
        record Start(long at, String text) {
        }
        List<Start> starts = new ArrayList<>();
        for (String line : file.split("\\R")) {
            Matcher time = TIME.matcher(line);
            List<Long> times = new ArrayList<>();
            int end = 0;
            while (time.find() && time.start() == end) {
                String part = time.group(3) == null ? "0" : time.group(3);
                times.add(Long.parseLong(time.group(1)) * 60_000 + Long.parseLong(time.group(2)) * 1000
                    + Math.round(Double.parseDouble("0." + part) * 1000));
                end = time.end();
            }
            String text = line.substring(end).replaceAll("\\p{Cntrl}|<[\\d:.]+>", "").strip();
            times.forEach(at -> starts.add(new Start(at, text)));
        }
        if (starts.isEmpty()) {
            return null;
        }
        starts.sort(Comparator.comparingLong(Start::at));
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < starts.size(); i++) {
            Start start = starts.get(i);
            long next = i + 1 < starts.size() ? starts.get(i + 1).at : Long.MAX_VALUE;
            // An empty line is where nobody sings
            if (!start.text.isEmpty()) {
                lines.add(new Line(start.text, start.at, Math.min(next, start.at + LONGEST)));
            }
        }
        return new Lyrics(List.copyOf(lines));
    }

    /** The same words for a song that takes this many times as long. */
    Lyrics stretched(double times) {
        return new Lyrics(this.lines.stream()
            .map(line -> new Line(line.text, Math.round(line.from * times), Math.round(line.to * times))).toList());
    }

    /** What is sung now, or null. */
    public Line at(long time) {
        for (Line line : this.lines) {
            if (time >= line.from && time < line.to) {
                return line;
            }
        }
        return null;
    }
}
