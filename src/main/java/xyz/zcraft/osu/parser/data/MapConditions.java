package xyz.zcraft.osu.parser.data;

import lombok.Builder;
import xyz.zcraft.osu.model.ModSettings;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Builder
public record MapConditions(
        String mods, Double accuracy,
        Integer great, Integer ok, Integer meh, Integer misses,
        Integer combo, boolean fc
) {
    private static final Pattern ACC = Pattern.compile("(\\d+(?:\\.\\d+)?)%");
    private static final Pattern COUNT = Pattern.compile("(\\d+)(great|ok|meh|miss|misses|x|combo)");
    private static final Set<String> MODS;

    static {
        final String PERMITTED_MODS_STR = "NM,EZ,DC,NF,HT,AC,BL,DT,FL,HD,HR,NC,PF,SD,ST,TC,AL,CL,DA,MR,SG,AP,RX,SO";
        MODS = Set.of(PERMITTED_MODS_STR.split(","));
    }

    public static MapConditions parse(List<String> tokens) {
        if (tokens == null) tokens = List.of();
        if (tokens.size() > 20) throw new IllegalArgumentException("Too many conditions");
        String mods = "";
        Double accuracy = null;
        Integer great = null, ok = null, meh = null, misses = null, combo = null;
        boolean fc = false, hasMods = false;
        Set<String> seen = new HashSet<>();
        for (String raw : tokens) {
            if (raw == null || raw.isBlank()) throw new IllegalArgumentException("No conditions given");
            String token = raw.toLowerCase(Locale.ROOT);
            var acc = ACC.matcher(token);
            var value = COUNT.matcher(token);
            String key;
            if (acc.matches()) {
                key = "ACC";
                accuracy = new BigDecimal(acc.group(1)).movePointLeft(2).doubleValue();
                if (!Double.isFinite(accuracy) || accuracy < 0 || accuracy > 1)
                    throw new IllegalArgumentException("Accuracy should be between 0 and 100");
            } else if (value.matches()) {
                int number;
                try {
                    number = Integer.parseInt(value.group(1));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Too many conditions");
                }
                key = switch (value.group(2)) {
                    case "great" -> "300";
                    case "ok" -> "100";
                    case "meh" -> "50";
                    case "miss", "misses" -> "Miss";
                    default -> "Combo";
                };
                switch (key) {
                    case "300" -> great = number;
                    case "100" -> ok = number;
                    case "50" -> meh = number;
                    case "Miss" -> misses = number;
                    case "Combo" -> combo = number;
                }
            } else if (token.equals("fc")) {
                key = "FC";
                fc = true;
            } else if (token.matches("\\+?[a-z].*")) {
                key = "Mod";
                if (hasMods) throw new IllegalArgumentException("Duplicate mod condition found");
                mods = parseMods(raw);
                hasMods = true;
            } else
                throw new IllegalArgumentException("Cannot parse token '" + raw + "'");
            if (!seen.add(key)) throw new IllegalArgumentException(key + " duplicated");
        }
        int miss = misses == null ? 0 : misses;

        if (fc && miss > 0) throw new IllegalArgumentException("FC condition mismatch");

        if ((mods.contains("SD") || mods.contains("PF")) && miss > 0)
            throw new IllegalArgumentException("SD/PF mod condition mismatch");

        if (mods.contains("PF") && ((accuracy != null && accuracy < 1) || (ok != null && ok > 0) || (meh != null && meh > 0)))
            throw new IllegalArgumentException("PF mod condition mismatch");

        if (accuracy != null && accuracy == 1 && (miss > 0 || (ok != null && ok > 0) || (meh != null && meh > 0)))
            throw new IllegalArgumentException("Accuracy condition mismatch");

        return new MapConditions(mods, accuracy, great, ok, meh, misses, combo, fc);
    }

    private static String parseMods(String token) {
        var parsed = ModSettings.parse(token);
        for (var mod : parsed)
            if (!MODS.contains(mod.getAcronym()))
                throw new IllegalArgumentException("Unsupported mod: " + mod.getAcronym());
        return ModSettings.format(parsed);
    }

    public void validate(int objects, int maxCombo) {
        if (objects <= 0 || objects > 1_000_000 || maxCombo <= 0)
            throw new IllegalArgumentException("Illegal object count");
        int miss = misses == null ? 0 : misses;
        if ((long) miss + (great == null ? 0 : great) + (ok == null ? 0 : ok) + (meh == null ? 0 : meh) > objects)
            throw new IllegalArgumentException("Object count is bigger than maximum " + objects);
        if (combo != null && (combo < 0 || combo > maxCombo - miss))
            throw new IllegalArgumentException("Combo count exceed maximum probable value " + (maxCombo - miss) + "x。");
        if ((fc || mods.contains("PF")) && combo != null && combo != maxCombo)
            throw new IllegalArgumentException("FC/PF condition mismatch");
    }

    public static MapConditions fcWithAcc(double accuracy) {
        return MapConditions.builder()
                .fc(true)
                .accuracy(accuracy)
                .build();
    }
}
