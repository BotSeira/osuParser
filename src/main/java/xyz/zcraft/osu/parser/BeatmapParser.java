package xyz.zcraft.osu.parser;

import org.apache.commons.lang3.tuple.Pair;
import xyz.zcraft.osu.parser.data.beatmap.HitObject;
import xyz.zcraft.osu.parser.data.beatmap.OsuBeatmap;
import xyz.zcraft.osu.parser.exception.ParseException;

import java.awt.*;
import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class BeatmapParser {
    public static OsuBeatmap parseBeatmap(Path beatmapPath) throws ParseException {
        try {
            OsuBeatmap beatmap = new OsuBeatmap();

            try {
                MessageDigest md = MessageDigest.getInstance("MD5");
                final byte[] digest = md.digest(Files.readAllBytes(beatmapPath));
                StringBuilder hexString = new StringBuilder();
                for (byte b : digest) {
                    hexString.append(String.format("%02x", b));
                }
                beatmap.setHash(hexString.toString());
            } catch (NoSuchAlgorithmException e) {
                throw new RuntimeException(e);
            }

            String currentSection = "";
            String currentStoryboardSection = "";

            try (BufferedReader reader = Files.newBufferedReader(beatmapPath, StandardCharsets.UTF_8)) {
                String line;
                boolean firstLine = true;

                while ((line = reader.readLine()) != null) {
                    if (firstLine) {
                        if (line.startsWith("\uFEFF")) {
                            line = line.substring(1);
                        }
                        firstLine = false;
                    }
                    line = line.trim();

                    if (line.startsWith("osu file format v")) {
                        beatmap.setFileFormatVersion(
                                Integer.parseInt(line.substring("osu file format v".length()))
                        );
                        continue;
                    }

                    if (line.startsWith("[") && line.endsWith("]")) {
                        currentSection = line;
                        continue;
                    }

                    if ((line.isEmpty() || line.startsWith("//")) && !"[Events]".equals(currentSection)) continue;

                    switch (currentSection) {
                        case "[General]" -> BeatmapFileParser.parseGeneralLine(beatmap, line);
                        case "[Editor]" -> BeatmapFileParser.parseEditorLine(beatmap, line);
                        case "[Metadata]" -> BeatmapFileParser.parseMetadataLine(beatmap, line);
                        case "[Difficulty]" -> BeatmapFileParser.parseDifficultyLine(beatmap, line);
                        case "[Events]" ->
                                currentStoryboardSection = BeatmapFileParser.parseStoryboardLine(beatmap, line, currentStoryboardSection);
                        case "[TimingPoints]" -> BeatmapFileParser.parseTimingPointsLine(beatmap, line);
                        case "[Colours]" -> BeatmapFileParser.parseColoursLine(beatmap, line);
                        case "[HitObjects]" -> BeatmapFileParser.parseHitObjectLine(beatmap, line);
                    }
                }
            }

            beatmap.setBpm(BeatmapAnalyzer.calculateBpm(beatmap));

            // Old beatmaps may not have an explicit ApproachRate.
            // In that case AR inherits OD.
            if (Double.isNaN(beatmap.getAr())) {
                beatmap.setAr(beatmap.getOd());
            }

            final Pair<Integer, Integer> len = BeatmapAnalyzer.calculateLengths(beatmap);

            beatmap.setTotalLength(len.getLeft());
            beatmap.setHitLength(len.getRight());

            return beatmap;
        } catch (Exception e) {
            throw new ParseException("Cannot parse beatmap", e);
        }
    }
}

class BeatmapFileParser {
    static void parseDifficultyLine(OsuBeatmap beatmap, String line) {
        String[] kv = line.split(":", 2);
        if (kv.length < 2) return;

        String key = kv[0].trim();
        double value = Double.parseDouble(kv[1].trim());

        switch (key) {
            case "HPDrainRate" -> beatmap.setHp(value);
            case "CircleSize" -> beatmap.setCs(value);
            case "ApproachRate" -> beatmap.setAr(value);
            case "OverallDifficulty" -> beatmap.setOd(value);
            case "SliderMultiplier" -> beatmap.setSliderMultiplier(value);
            case "SliderTickRate" -> beatmap.setSliderTickRate(value);
        }
    }

    static void parseGeneralLine(OsuBeatmap beatmap, String line) {
        String[] kv = line.split(":", 2);
        if (kv.length < 2) return;

        String key = kv[0].trim();
        String value = kv[1].trim();

        switch (key) {
            case "AudioFilename" -> beatmap.setAudioFileName(value);
            case "AudioLeadIn" -> beatmap.setAudioLeadIn(parseLongSafe(value));
            case "PreviewTime" -> beatmap.setPreviewTime(parseLongSafe(value));
            case "Countdown" -> beatmap.setCountdown(parseLongSafe(value));
            case "SampleSet" -> beatmap.setSampleSet(value);
            case "StackLeniency" -> beatmap.setStackLeniency(parseDoubleSafe(value));
            case "Mode" -> beatmap.setMode(parseIntSafe(value));
            case "LetterboxInBreaks" -> beatmap.setLetterboxInBreaks(parseIntSafe(value));
            case "UseSkinSprites" -> beatmap.setUseSkinSprites(parseIntSafe(value));
            case "OverlayPosition" -> beatmap.setOverlayPosition(value);
            case "SkinPreference" -> beatmap.setSkinPreference(value);
            case "EpilepsyWarning" -> beatmap.setEpilepsyWarning(parseIntSafe(value));
            case "CountdownOffset" -> beatmap.setCountdownOffset(parseIntSafe(value));
            case "SpecialStyle" -> beatmap.setSpecialStyle(parseIntSafe(value));
            case "WidescreenStoryboard" -> beatmap.setWidescreenStoryboard(parseIntSafe(value));
            case "SamplesMatchPlaybackRate" -> beatmap.setSamplesMatchPlaybackRate(parseIntSafe(value));
        }
    }

    static void parseEditorLine(OsuBeatmap beatmap, String line) {
        String[] kv = line.split(":", 2);
        if (kv.length < 2) return;

        String key = kv[0].trim();
        String value = kv[1].trim();

        switch (key) {
            case "Bookmarks" -> beatmap.setBookmarks(parseLongListSafe(value));
            case "DistanceSpacing" -> beatmap.setDistanceSpacing(parseDoubleSafe(value));
            case "BeatDivisor" -> beatmap.setBeatDivisor(parseIntSafe(value));
            case "GridSize" -> beatmap.setGridSize(parseIntSafe(value));
            case "TimelineZoom" -> beatmap.setTimelineZoom(parseDoubleSafe(value));
        }
    }

    static String parseStoryboardLine(OsuBeatmap beatmap, String line, String section) {
        if (line.startsWith("//")) {
            return line;
        }

        if (("//Background and Video events".equals(section) || section == null || section.isEmpty()) && line.startsWith("0,")) {
            String[] kv = line.split(",");
            if (kv.length == 5) {
                beatmap.getBgAndVideoEvents().add(new OsuBeatmap.Event.BackgroundEvent(
                        parseLongSafe(kv[1]),
                        kv[2],
                        parseIntSafe(kv[3]),
                        parseIntSafe(kv[4])
                ));
            }
        } else if (("//Background and Video events".equals(section) || section == null || section.isEmpty()) && (line.startsWith("1,") || line.startsWith("Video,"))) {
            String[] kv = line.split(",");
            if (kv.length == 5) {
                beatmap.getBgAndVideoEvents().add(new OsuBeatmap.Event.VideoEvent(
                        parseLongSafe(kv[1]),
                        kv[2],
                        parseIntSafe(kv[3]),
                        parseIntSafe(kv[4])
                ));
            }
        } else if (("//Break Periods".equals(section) || section == null || section.isEmpty()) && (line.startsWith("2,") || line.startsWith("Break,"))) {
            String[] kv = line.split(",");
            if (kv.length == 3) {
                beatmap.getBreakEvents().add(new OsuBeatmap.Event.BreakEvent(
                        parseLongSafe(kv[1]),
                        parseLongSafe(kv[2])
                ));
            }
        } else {
            switch (section) {
                case "//Storyboard Layer 0 (Background)" ->
                        beatmap.getStoryBoardLayer0().add(new OsuBeatmap.Event.StoryboardEvent(line));
                case "//Storyboard Layer 1 (Fail)" ->
                        beatmap.getStoryBoardLayer1().add(new OsuBeatmap.Event.StoryboardEvent(line));
                case "//Storyboard Layer 2 (Pass)" ->
                        beatmap.getStoryBoardLayer2().add(new OsuBeatmap.Event.StoryboardEvent(line));
                case "//Storyboard Layer 3 (Foreground)" ->
                        beatmap.getStoryBoardLayer3().add(new OsuBeatmap.Event.StoryboardEvent(line));
                case "//Storyboard Layer 4 (Overlay)" ->
                        beatmap.getStoryBoardLayer4().add(new OsuBeatmap.Event.StoryboardEvent(line));
                case "//Storyboard Sound Samples" ->
                        beatmap.getAudioSampleEvents().add(new OsuBeatmap.Event.StoryboardEvent(line));
            }
        }

        return section;
    }

    static void parseMetadataLine(OsuBeatmap beatmap, String line) {
        String[] kv = line.split(":", 2);

        String key = kv[0].trim();
        String value = kv.length < 2 ? "" : kv[1].trim();

        switch (key) {
            case "Title" -> beatmap.setTitle(value);
            case "TitleUnicode" -> beatmap.setTitleUnicode(value);
            case "Artist" -> beatmap.setArtist(value);
            case "ArtistUnicode" -> beatmap.setArtistUnicode(value);
            case "Creator" -> beatmap.setCreator(value);
            case "Version" -> beatmap.setVersion(value);
            case "Source" -> beatmap.setSource(value);
            case "Tags" -> beatmap.setTags(List.of(value.split(",")));
            case "BeatmapID" -> beatmap.setBeatmapId(parseLongSafe(value));
            case "BeatmapSetID" -> beatmap.setBeatmapSetId(parseLongSafe(value));
        }
    }

    static void parseHitObjectLine(OsuBeatmap beatmap, String line) {
        HitObject obj = new HitObject();
        obj.setRawData(line);
        String[] parts = line.split(",");

        obj.setX(Objects.requireNonNull(parseIntSafe(parts[0]), "Invalid hit object x"));
        obj.setY(Objects.requireNonNull(parseIntSafe(parts[1]), "Invalid hit object y"));
        obj.setTime(Objects.requireNonNull(parseLongSafe(parts[2]), "Invalid hit object time"));
        obj.setTypeFlag(Objects.requireNonNull(parseIntSafe(parts[3]), "Invalid hit object type"));
        obj.setHitSoundFlag(Objects.requireNonNull(parseIntSafe(parts[4]), "Invalid hit object hitSound"));

        obj.setNewCombo((obj.getTypeFlag() & 4) > 0);

        if ((obj.getTypeFlag() & 1) > 0) {
            obj.setObjectType(HitObject.ObjectType.HIT_CIRCLE);
        } else if ((obj.getTypeFlag() & 2) > 0) {
            obj.setObjectType(HitObject.ObjectType.SLIDER);
            if (parts.length > 5) {
                String[] curveData = parts[5].split("\\|");
                obj.setCurveType(curveData[0]);
                for (int i = 1; i < curveData.length; i++) {
                    String[] coords = curveData[i].split(":");
                    obj.getControlPoints().add(new HitObject.ControlPoint(Double.parseDouble(coords[0]), Double.parseDouble(coords[1])));
                }
            }
            if (parts.length > 6) obj.setSlides(Objects.requireNonNull(parseIntSafe(parts[6]), "Invalid slider slides"));
            if (parts.length > 7) obj.setLength(Double.parseDouble(parts[7]));
        } else if ((obj.getTypeFlag() & 8) > 0) {
            obj.setObjectType(HitObject.ObjectType.SPINNER);
            obj.setEndTime(Objects.requireNonNull(parseIntSafe(parts[5]), "Invalid spinner endTime"));
        }

        beatmap.getHitObjects().add(obj);
    }

    static void parseTimingPointsLine(OsuBeatmap beatmap, String line) {
        final String[] split = line.split(",");
        beatmap.getTimingPoints().add(
                new OsuBeatmap.TimingPoint(
                        parseLongSafe(split[0]),
                        parseDoubleSafe(split[1]),
                        parseIntSafe(split, 2, 0),
                        parseIntSafe(split, 3, 0),
                        parseIntSafe(split, 4, 0),
                        parseIntSafe(split, 5, 0),
                        parseIntSafe(split, 6, 1),
                        parseIntSafe(split, 7, 0)
                ));
    }

    static void parseColoursLine(OsuBeatmap beatmap, String line) {
        final String[] kv = line.split(":", 2);
        if (kv.length < 2) return;
        String key = kv[0].trim();
        if (!key.regionMatches(true, 0, "Combo", 0, "Combo".length())) return;
        final String[] rgb = kv[1].split(",");
        if (rgb.length < 3) return;
        Integer r = parseIntSafe(rgb[0]);
        Integer g = parseIntSafe(rgb[1]);
        Integer b = parseIntSafe(rgb[2]);
        if (r == null || g == null || b == null) return;

        Color c = new Color(r, g, b);
        beatmap.getColours().add(c);
    }

    private static Long parseLongSafe(String value) {
        if (value == null) return null;
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            // Ignoring
        }

        try {
            return (long) Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            // Ignoring
        }

        return null;
    }

    private static Integer parseIntSafe(String value) {
        if (value == null) return null;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            // Ignoring
        }

        try {
            return (int) Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            // Ignoring
        }

        return null;
    }

    private static Integer parseIntSafe(String[] arr, int idx, Integer fallback) {
        if (arr == null) return null;
        if (idx < 0 || idx >= arr.length) return fallback;
        String value = arr[idx];
        if (value == null) return null;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            // Ignoring
        }

        try {
            return (int) Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            // Ignoring
        }

        return null;
    }

    private static Double parseDoubleSafe(String value) {
        if (value == null) return null;
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static List<Long> parseLongListSafe(String value) {
        try {
            final String[] split = value.split(",");
            final ArrayList<Long> values = new ArrayList<>();
            for (String s : split) {
                values.add(Objects.requireNonNull(parseLongSafe(s)));
            }
            return values;
        } catch (Exception e) {
            return List.of();
        }
    }
}
