package cn.qingtianxiaoyu.rhythmcmaker.chart;

import cn.qingtianxiaoyu.rhythmcmaker.common.importing.ChartImportProgress;
import cn.qingtianxiaoyu.rhythmcmaker.common.importing.ImportedSceneSelection;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class ChartImportRegression {
    public static void main(String[] args) throws Exception {
        verifyRhythmc2DisplayNamesCreateDefaultScenes();
        verifyRhythmc2WithoutInitialUsesGeneratedDefault();
        verifyStableSceneIdsAreNotRecreated();
        verifyInitialSceneFieldSelection();
        verifyImportProgress();
        if (args.length > 0) verifyLegacyFixtures(Path.of(args[0]));
        System.out.println("ChartImportRegression passed");
    }

    private static void verifyRhythmc2DisplayNamesCreateDefaultScenes() throws Exception {
        JsonObject legacy = JsonParser.parseString("""
                {
                  "frames": [],
                  "effects": [
                    {"effect-type": "ARENA", "start-tick": 20, "arena": "tojita_sekai_drop_before"},
                    {"effect-type": "ARENA", "start-tick": 40, "arena": "tojita_sekai_drop_after"}
                  ]
                }
                """).getAsJsonObject();
        JsonObject converted = ChartStorage.convertRhythmc2ToRhythmc3(legacy, "charter", 1.0, 0L,
                "tojita_sekai_intro", 4, 120.0);
        ChartManifest chart = new ChartManifest();
        chart.initialArena = "tojita_sekai_intro";
        for (var effect : converted.getAsJsonArray("effects")) {
            chart.effects.add(effect.getAsJsonObject().deepCopy());
        }

        List<String> names = ChartStorage.referencedSceneNames(chart);
        require(names.size() == 3, "2.0 display-name scene references were not collected completely");
        require(names.contains("tojita_sekai_intro"), "2.0 initial display name is missing");
        require(names.contains("tojita_sekai_drop_before"), "first 2.0 ARENA display name is missing");
        require(names.contains("tojita_sekai_drop_after"), "second 2.0 ARENA display name is missing");
    }

    private static void verifyRhythmc2WithoutInitialUsesGeneratedDefault() throws Exception {
        JsonObject legacy = JsonParser.parseString("""
                {
                  "frames": [],
                  "effects": [
                    {"effect-type": "ARENA", "start-tick": 20, "arena": "first_effect"},
                    {"effect-type": "ARENA", "start-tick": 40, "arena": "second_effect"}
                  ]
                }
                """).getAsJsonObject();
        JsonObject converted = ChartStorage.convertRhythmc2ToRhythmc3(
                legacy, "charter", 1.0, 0L, "", 4, 120.0);
        ChartManifest chart = new ChartManifest();
        for (var effect : converted.getAsJsonArray("effects")) {
            chart.effects.add(effect.getAsJsonObject().deepCopy());
        }
        List<String> names = ChartStorage.referencedSceneNames(chart);
        require(names.equals(List.of("first_effect", "second_effect")),
                "2.0 scenes without an initial-arena must remain ordered effect references");
        ImportedSceneSelection.Selection selection = ImportedSceneSelection.select(
                chart.initialArena,
                names.stream().map(name -> new ImportedSceneSelection.Candidate(null, name)).toList());
        require(selection.generatedDefault() && selection.effectIndexes().equals(List.of(0, 1)),
                "2.0 without an initial scene must generate the default scene first");
    }

    private static void verifyStableSceneIdsAreNotRecreated() throws Exception {
        ChartManifest chart = new ChartManifest();
        chart.initialArena = "arena_00000000000000000000000000";
        JsonObject effect = new JsonObject();
        effect.addProperty("effectType", "ARENA");
        JsonObject properties = new JsonObject();
        properties.addProperty("arena", "arena_10000000000000000000000000");
        effect.add("properties", properties);
        chart.effects.add(effect);

        List<String> names = ChartStorage.referencedDisplayNames(chart);
        require(names.isEmpty(), "stable scene IDs must not create duplicate default scenes");
    }

    private static void verifyInitialSceneFieldSelection() {
        List<ImportedSceneSelection.Candidate> rhythmc2 = List.of(
                new ImportedSceneSelection.Candidate(null, "intro"),
                new ImportedSceneSelection.Candidate(null, "drop_before"),
                new ImportedSceneSelection.Candidate(null, "drop_after"));
        ImportedSceneSelection.Selection rhythmc2Selection =
                ImportedSceneSelection.select("intro", rhythmc2);
        require(rhythmc2Selection.initialIndex() == 0
                        && rhythmc2Selection.effectIndexes().equals(List.of(1, 2)),
                "2.0 initial-arena must define the first scene and leave effects after it");

        List<ImportedSceneSelection.Candidate> rhythmc3 = List.of(
                new ImportedSceneSelection.Candidate("arena_a", "A"),
                new ImportedSceneSelection.Candidate("arena_b", "B"),
                new ImportedSceneSelection.Candidate("arena_c", "C"));
        ImportedSceneSelection.Selection promoted = ImportedSceneSelection.select(
                "arenas/arena_b.rma", rhythmc3);
        require(promoted.initialIndex() == 1 && promoted.effectIndexes().equals(List.of(0, 2)),
                "3.0 initialArena must promote the referenced scene instead of using upload order");

        ImportedSceneSelection.Selection generated = ImportedSceneSelection.select("", rhythmc3);
        require(generated.generatedDefault() && generated.effectIndexes().equals(List.of(0, 1, 2)),
                "3.0 without initialArena must keep the default scene and import every upload from scene 2");

        ImportedSceneSelection.Selection unmatched = ImportedSceneSelection.select(
                "arenas/missing.rma", rhythmc3);
        require(unmatched.generatedDefault() && unmatched.effectIndexes().equals(List.of(0, 1, 2)),
                "unmatched initialArena must fall back to the generated default initial scene");
    }

    private static void verifyImportProgress() {
        ChartImportProgress progress = new ChartImportProgress("chart", ChartImportProgress.Stage.IMPORTING_SCENES, 3, 8);
        require(progress.percent() == 37, "scene import progress calculation is incorrect");
        require(ChartImportProgress.percent(null, ChartImportProgress.Stage.READING_CHART, 25).percent() == 25,
                "stage progress calculation is incorrect");
    }

    private static void verifyLegacyFixtures(Path chartPath) throws Exception {
        List<Path> fixtures;
        if (Files.isDirectory(chartPath)) {
            try (var paths = Files.list(chartPath)) {
                fixtures = paths.filter(path -> path.getFileName().toString().toLowerCase().endsWith(".json"))
                        .sorted().toList();
            }
        } else {
            fixtures = List.of(chartPath);
        }
        for (Path fixture : fixtures) verifyLegacyFixture(fixture);
        System.out.println("Verified legacy 2.0 fixtures: " + fixtures.size());
    }

    private static void verifyLegacyFixture(Path chartFile) throws Exception {
        JsonObject legacy = JsonParser.parseReader(Files.newBufferedReader(chartFile)).getAsJsonObject();
        JsonObject meta = legacy.has("meta") && legacy.get("meta").isJsonObject()
                ? legacy.getAsJsonObject("meta") : new JsonObject();
        String initialArena = meta.has("initial-arena") ? meta.get("initial-arena").getAsString() : "initial_arena";
        List<String> expectedNames = new ArrayList<>();
        if (initialArena != null && !initialArena.isBlank()) expectedNames.add(initialArena);
        if (legacy.has("effects") && legacy.get("effects").isJsonArray()) {
            for (var element : legacy.getAsJsonArray("effects")) {
                if (!element.isJsonObject()) continue;
                JsonObject effect = element.getAsJsonObject();
                String type = effect.has("effect-type") ? effect.get("effect-type").getAsString() : "";
                if (!type.equalsIgnoreCase("ARENA") || !effect.has("arena")) continue;
                String name = effect.get("arena").getAsString();
                if (name != null && !name.isBlank() && !expectedNames.contains(name)) expectedNames.add(name);
            }
        }
        JsonObject converted = ChartStorage.convertRhythmc2ToRhythmc3(legacy, "charter", 1.0, 0L,
                initialArena, 4, 120.0);
        ChartManifest chart = new ChartManifest();
        chart.initialArena = initialArena;
        for (var effect : converted.getAsJsonArray("effects")) {
            chart.effects.add(effect.getAsJsonObject().deepCopy());
        }
        List<String> names = ChartStorage.referencedSceneNames(chart);
        for (String expected : expectedNames) {
            require(names.contains(expected), "fixture display-name scene reference is missing: " + expected);
        }
        System.out.println("Verified 2.0 fixture: " + chartFile.getFileName() + " scenes=" + names.size());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
