import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Zero-dependency JDK 21 HTTP server for the BioQuest GATE Biotechnology 2027 Adaptive Platform.
 * Solely dedicated to GATE Biotechnology (BT) preparation: serves static UI views and adaptive /api/* endpoints.
 */
public class BioQuestServer {

    private static final int PORT = Integer.parseInt(System.getProperty("bioquest.port", "8080"));
    private static final Path STATIC_DIR = Paths.get("src/main/resources/static");
    private static final Path QUESTIONS_DIR = Paths.get("data/questions");
    private static final Path BLUEPRINTS_DIR = Paths.get("data/blueprints");
    private static final Path SYLLABUS_DIR = Paths.get("data/syllabus");
    private static final Path ATTEMPTS_DIR = Paths.get("data/attempts");
    private static final Path PROGRESS_DIR = Paths.get("data/progress");
    private static final Path REPORTS_DIR = Paths.get("data/reports");
    private static final Path DRAFTS_DIR = Paths.get("data/drafts");

    private static final int[] SPACED_INTERVALS_DAYS = {1, 2, 7, 21, 45};

    public static void main(String[] args) throws IOException {
        Files.createDirectories(ATTEMPTS_DIR);
        Files.createDirectories(PROGRESS_DIR);
        Files.createDirectories(REPORTS_DIR);
        Files.createDirectories(DRAFTS_DIR);

        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
        server.createContext("/api/", BioQuestServer::handleApi);
        server.createContext("/", BioQuestServer::handleStatic);
        server.setExecutor(null);
        System.out.println("BioQuest GATE BT 2027 Adaptive Portal running at http://localhost:" + PORT);
        server.start();
    }

    private static void handleStatic(HttpExchange exchange) throws IOException {
        String reqPath = exchange.getRequestURI().getPath();
        if (reqPath.equals("/")) reqPath = "/index.html";
        Path filePath = STATIC_DIR.resolve(reqPath.substring(1)).normalize();

        if (!filePath.startsWith(STATIC_DIR) || !Files.exists(filePath) || Files.isDirectory(filePath)) {
            sendText(exchange, 404, "Not Found", "text/plain");
            return;
        }

        String contentType = getContentType(filePath.toString());
        byte[] bytes = Files.readAllBytes(filePath);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void handleApi(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String query = exchange.getRequestURI().getRawQuery();
        Map<String, String> params = parseQuery(query);
        String method = exchange.getRequestMethod();

        if ("OPTIONS".equalsIgnoreCase(method)) {
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET,POST,OPTIONS");
            exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
            exchange.sendResponseHeaders(204, -1);
            return;
        }

        try {
            if ("GET".equalsIgnoreCase(method) && path.startsWith("/api/blueprint/")) {
                handleGetBlueprint(exchange, path.substring("/api/blueprint/".length()), params);
                return;
            }
            if ("GET".equalsIgnoreCase(method) && path.startsWith("/api/exam/")) {
                handleGetExam(exchange, path.substring("/api/exam/".length()), params);
                return;
            }
            if ("POST".equalsIgnoreCase(method) && path.equals("/api/submit")) {
                handleSubmit(exchange);
                return;
            }
            if ("GET".equalsIgnoreCase(method) && path.equals("/api/attempts")) {
                handleGetAttempts(exchange);
                return;
            }
            if ("GET".equalsIgnoreCase(method) && path.equals("/api/syllabus")) {
                handleGetSyllabus(exchange);
                return;
            }
            if ("GET".equalsIgnoreCase(method) && path.equals("/api/pyq")) {
                handleGetPyq(exchange, params);
                return;
            }
            if ("GET".equalsIgnoreCase(method) && path.equals("/api/mistakes")) {
                handleGetMistakes(exchange, params);
                return;
            }
            if ("GET".equalsIgnoreCase(method) && path.equals("/api/mistakes/export.csv")) {
                handleExportMistakesCsv(exchange);
                return;
            }
            if ("POST".equalsIgnoreCase(method) && path.startsWith("/api/mistakes/") && path.endsWith("/resolve")) {
                handleResolveMistake(exchange, path);
                return;
            }
            if ("POST".equalsIgnoreCase(method) && path.startsWith("/api/mistakes/") && path.endsWith("/tag")) {
                handleTagMistake(exchange, path);
                return;
            }
            if ("GET".equalsIgnoreCase(method) && path.equals("/api/analytics")) {
                handleGetAnalytics(exchange);
                return;
            }
            if ("GET".equalsIgnoreCase(method) && path.equals("/api/planner")) {
                handleGetPlanner(exchange);
                return;
            }
            if ("GET".equalsIgnoreCase(method) && path.equals("/api/resources")) {
                handleGetResources(exchange);
                return;
            }
            if ("GET".equalsIgnoreCase(method) && path.equals("/api/flashcards")) {
                handleGetFlashcards(exchange, params);
                return;
            }
            if ("POST".equalsIgnoreCase(method) && path.equals("/api/ai-explain")) {
                handleAiExplain(exchange);
                return;
            }
            if ("GET".equalsIgnoreCase(method) && path.equals("/api/predictions")) {
                handleGetPredictions(exchange);
                return;
            }
            if ("POST".equalsIgnoreCase(method) && path.equals("/api/ai-predict-question")) {
                handleAiPredictQuestion(exchange);
                return;
            }
            if ("POST".equalsIgnoreCase(method) && path.equals("/api/report-question")) {
                handleReportQuestion(exchange);
                return;
            }
            if ("POST".equalsIgnoreCase(method) && path.equals("/api/draft")) {
                handleSaveDraft(exchange);
                return;
            }
            if ("GET".equalsIgnoreCase(method) && path.equals("/api/draft/active")) {
                handleGetLatestDraft(exchange);
                return;
            }
            if ("GET".equalsIgnoreCase(method) && path.startsWith("/api/draft/")) {
                handleGetDraft(exchange, path.substring("/api/draft/".length()));
                return;
            }
            sendText(exchange, 404, "{\"error\":\"Unknown API endpoint\"}", "application/json");
        } catch (Exception e) {
            e.printStackTrace();
            sendText(exchange, 500, toJson(Map.of("error", String.valueOf(e.getMessage()))), "application/json");
        }
    }

    private static void handleGetBlueprint(HttpExchange exchange, String rawName, Map<String, String> params) throws IOException {
        String name = rawName.replaceAll("[^a-zA-Z0-9_-]", "");
        Path bpFile = BLUEPRINTS_DIR.resolve(name + ".json");
        if (Files.exists(bpFile)) {
            sendText(exchange, 200, Files.readString(bpFile, StandardCharsets.UTF_8), "application/json");
            return;
        }
        Map<String, Object> bp = new LinkedHashMap<>();
        int count = parseInt(params.get("count"), 20);
        int duration = Math.max(15, count * 2);
        if (name.matches("pyq-\\d{4}")) {
            String yr = name.substring(4);
            int yrInt = parseInt(yr, 2026);
            int actualQs = (int) loadAllQuestions().stream()
                    .filter(q -> "OFFICIAL_PYQ".equals(q.get("questionOrigin")) && asInt(q.get("year")) == yrInt)
                    .count();
            int expectedQs = actualQs > 0 ? actualQs : (yrInt < 2010 ? 28 : 65);
            bp.put("name", yrInt < 2010
                    ? "GATE " + yr + " Biotechnology Section (" + (yrInt == 2008 ? "XL-L" : "XL-J") + ")"
                    : "GATE BT " + yr + " Official Paper Simulation");
            bp.put("duration", yrInt < 2010 ? Math.max(45, expectedQs * 2) : 180);
            bp.put("mode", "PYQ_" + yr);
            bp.put("subjects", yrInt < 2010
                    ? Map.of("Biotechnology Section", expectedQs)
                    : Map.of("General Aptitude", 10, "Biotechnology", Math.max(0, expectedQs - 10)));
        } else if ("ai-predicted-2027".equalsIgnoreCase(name)) {
            bp.put("name", "AI-Predicted GATE BT 2027 Simulation (65 Qs, 100M)");
            bp.put("duration", 180);
            bp.put("mode", "AI_PREDICTED_2027");
            Map<String, Object> subs = new LinkedHashMap<>();
            subs.put("General Aptitude", 10);
            subs.put("Engineering Mathematics", 9);
            subs.put("Core Biotechnology (Predicted + Weak Gaps)", 46);
            bp.put("subjects", subs);
        } else if ("nat-math-drill".equalsIgnoreCase(name)) {
            int natCount = parseInt(params.get("count"), 15);
            bp.put("name", "Parameterized NAT & Engineering Math Speed Drill (" + natCount + " Fresh Qs)");
            bp.put("duration", Math.max(20, natCount * 2 + 5));
            bp.put("mode", "NAT_MATH_DRILL");
            Map<String, Object> subs = new LinkedHashMap<>();
            subs.put("Engineering Mathematics NAT", Math.max(1, natCount * 2 / 5));
            subs.put("Bioprocess & Bioenergetics NAT", natCount - Math.max(1, natCount * 2 / 5));
            bp.put("subjects", subs);
        } else if ("custom".equalsIgnoreCase(name)) {
            String label = params.getOrDefault("topicName", params.getOrDefault("subject", params.getOrDefault("section", "Custom Practice")));
            bp.put("name", "Targeted BT Practice — " + label);
            bp.put("duration", duration);
            bp.put("mode", "CUSTOM");
            bp.put("subjects", Map.of("Custom Selection", count));
        } else {
            sendText(exchange, 404, "{\"error\":\"Blueprint not found\"}", "application/json");
            return;
        }
        sendText(exchange, 200, toJson(bp), "application/json");
    }

    private static void handleGetExam(HttpExchange exchange, String rawName, Map<String, String> params) throws IOException {
        String name = rawName.replaceAll("[^a-zA-Z0-9_-]", "");
        List<Map<String, Object>> allQuestions = loadAllQuestions();
        Map<String, Map<String, Object>> topicProgress = loadTopicProgress();
        Map<Long, Map<String, Object>> qProgress = loadQuestionProgress();
        Map<Long, Map<String, Object>> mistakes = loadMistakes();
        boolean includeAnswers = "true".equalsIgnoreCase(params.get("studyMode"));

        List<Map<String, Object>> chosen;
        if (name.matches("pyq-\\d{4}") || params.containsKey("year")) {
            int year = parseInt(params.containsKey("year") ? params.get("year") : name.substring(4), 2026);
            chosen = allQuestions.stream()
                    .filter(q -> "OFFICIAL_PYQ".equals(q.get("questionOrigin")) && asInt(q.get("year")) == year)
                    .sorted(Comparator.comparingLong(q -> asLong(q.get("id"))))
                    .collect(Collectors.toList());
        } else if ("gate-2027-bt".equalsIgnoreCase(name)) {
            chosen = buildGate2027FullMock(allQuestions, topicProgress, qProgress);
        } else if ("ai-predicted-2027".equalsIgnoreCase(name)) {
            chosen = buildAiPredicted2027Mock(allQuestions, topicProgress, qProgress);
        } else if ("nat-math-drill".equalsIgnoreCase(name)) {
            int count = parseInt(params.get("count"), 15);
            chosen = buildParameterizedNatMathDrill(count);
        } else if ("adaptive-weekly".equalsIgnoreCase(name)) {
            int count = parseInt(params.get("count"), 25);
            chosen = selectAdaptiveQuestions(allQuestions, topicProgress, qProgress, count, false);
        } else if ("mistake-drill".equalsIgnoreCase(name)) {
            int count = parseInt(params.get("count"), 20);
            chosen = selectMistakeDrill(allQuestions, mistakes, count);
        } else if ("weak-topics".equalsIgnoreCase(name)) {
            int count = parseInt(params.get("count"), 20);
            chosen = selectWeakTopicQuestions(allQuestions, topicProgress, qProgress, count);
        } else if ("revision-due".equalsIgnoreCase(name)) {
            int count = parseInt(params.get("count"), 20);
            chosen = selectDueRevisionQuestions(allQuestions, topicProgress, count);
        } else if ("new-2027".equalsIgnoreCase(name)) {
            int count = parseInt(params.get("count"), 25);
            chosen = selectNew2027Questions(allQuestions, qProgress, count);
        } else if ("custom".equalsIgnoreCase(name)) {
            chosen = selectCustomFiltered(allQuestions, qProgress, params);
        } else {
            Path bpFile = BLUEPRINTS_DIR.resolve(name + ".json");
            if (!Files.exists(bpFile)) {
                sendText(exchange, 404, "[]", "application/json");
                return;
            }
            Map<String, Object> bp = parseObject(Files.readString(bpFile, StandardCharsets.UTF_8));
            @SuppressWarnings("unchecked")
            Map<String, Object> subjects = (Map<String, Object>) bp.get("subjects");
            chosen = new ArrayList<>();
            Set<Long> usedIds = new HashSet<>();
            if (subjects != null) {
                for (Map.Entry<String, Object> entry : subjects.entrySet()) {
                    String subj = entry.getKey();
                    int count = ((Number) entry.getValue()).intValue();
                    List<Map<String, Object>> matching = allQuestions.stream()
                            .filter(q -> !"REMOVED_ARCHIVED".equals(q.get("syllabusStatus")))
                            .filter(q -> matchesBucket(q, subj))
                            .filter(q -> !usedIds.contains(asLong(q.get("id"))))
                            .collect(Collectors.toList());
                    Collections.shuffle(matching);
                    for (int i = 0; i < Math.min(count, matching.size()); i++) {
                        usedIds.add(asLong(matching.get(i).get("id")));
                        chosen.add(matching.get(i));
                    }
                }
            }
        }

        List<Map<String, Object>> responseList = new ArrayList<>();
        for (Map<String, Object> q : chosen) {
            Map<String, Object> item = new LinkedHashMap<>(q);
            if (!includeAnswers) {
                item.remove("answer");
                item.remove("correctAnswer");
                item.remove("explanation");
                item.remove("officialAnswerKeyReference");
            }
            responseList.add(item);
        }
        sendText(exchange, 200, toJson(responseList), "application/json");
    }

    /**
     * Exact Official GATE 2027 BT Full Mock Blueprint:
     * - General Aptitude (GA): 5 x 1M + 5 x 2M = 10 Qs, 15 marks
     * - Engineering Mathematics (Sec 1): 5 x 1M + 4 x 2M = 9 Qs, 13 marks
     * - Core Biotechnology (Sec 2..6): 20 x 1M + 26 x 2M = 46 Qs, 72 marks
     * Total = 65 unique questions, 100 marks, zero REMOVED_ARCHIVED topics.
     */
    private static List<Map<String, Object>> buildGate2027FullMock(
            List<Map<String, Object>> allQuestions,
            Map<String, Map<String, Object>> topicProgress,
            Map<Long, Map<String, Object>> qProgress) {

        List<Map<String, Object>> gaPool = allQuestions.stream()
                .filter(q -> "General Aptitude".equalsIgnoreCase(String.valueOf(q.get("section"))))
                .filter(q -> !"REMOVED_ARCHIVED".equals(q.get("syllabusStatus")))
                .collect(Collectors.toList());
        List<Map<String, Object>> mathPool = allQuestions.stream()
                .filter(q -> "Engineering Mathematics".equalsIgnoreCase(String.valueOf(q.get("section"))))
                .filter(q -> !"REMOVED_ARCHIVED".equals(q.get("syllabusStatus")))
                .collect(Collectors.toList());
        List<Map<String, Object>> coreBtPool = allQuestions.stream()
                .filter(q -> !"General Aptitude".equalsIgnoreCase(String.valueOf(q.get("section"))))
                .filter(q -> !"Engineering Mathematics".equalsIgnoreCase(String.valueOf(q.get("section"))))
                .filter(q -> !"REMOVED_ARCHIVED".equals(q.get("syllabusStatus")))
                .collect(Collectors.toList());

        Set<Long> used = new HashSet<>();
        List<Map<String, Object>> gaList = new ArrayList<>();
        List<Map<String, Object>> mathList = new ArrayList<>();
        List<Map<String, Object>> coreList = new ArrayList<>();

        pickByMarksAndAdaptive(gaPool, 1, 5, topicProgress, qProgress, used, gaList);
        pickByMarksAndAdaptive(gaPool, 2, 5, topicProgress, qProgress, used, gaList);

        pickByMarksAndAdaptive(mathPool, 1, 5, topicProgress, qProgress, used, mathList);
        pickByMarksAndAdaptive(mathPool, 2, 4, topicProgress, qProgress, used, mathList);

        pickByMarksAndAdaptive(coreBtPool, 1, 20, topicProgress, qProgress, used, coreList);
        pickByMarksAndAdaptive(coreBtPool, 2, 26, topicProgress, qProgress, used, coreList);

        List<Map<String, Object>> result = new ArrayList<>();
        result.addAll(gaList);
        // Order technical questions smoothly by 1M first, then 2M (matching official GATE paper flow)
        List<Map<String, Object>> techList = new ArrayList<>();
        techList.addAll(mathList);
        techList.addAll(coreList);
        techList.sort(Comparator.comparingInt(q -> asInt(q.get("marks"))));
        result.addAll(techList);

        while (result.size() < 65) {
            Optional<Map<String, Object>> extra = coreBtPool.stream()
                    .filter(q -> !used.contains(asLong(q.get("id"))))
                    .findFirst();
            if (extra.isEmpty()) break;
            used.add(asLong(extra.get().get("id")));
            result.add(extra.get());
        }
        return result;
    }

    private static void pickByMarksAndAdaptive(
            List<Map<String, Object>> pool,
            int marks,
            int targetCount,
            Map<String, Map<String, Object>> topicProgress,
            Map<Long, Map<String, Object>> qProgress,
            Set<Long> used,
            List<Map<String, Object>> out) {

        List<Map<String, Object>> candidates = pool.stream()
                .filter(q -> asInt(q.get("marks")) == marks)
                .filter(q -> !used.contains(asLong(q.get("id"))))
                .collect(Collectors.toList());

        List<Map<String, Object>> selected = scoreAndSelect40302010(candidates, topicProgress, qProgress, targetCount);
        for (Map<String, Object> q : selected) {
            used.add(asLong(q.get("id")));
            out.add(q);
        }
        if (selected.size() < targetCount) {
            Collections.shuffle(candidates);
            for (Map<String, Object> q : candidates) {
                if (selected.size() >= targetCount) break;
                long id = asLong(q.get("id"));
                if (!used.contains(id)) {
                    used.add(id);
                    out.add(q);
                    selected.add(q);
                }
            }
        }
    }

    private static List<Map<String, Object>> selectAdaptiveQuestions(
            List<Map<String, Object>> allQuestions,
            Map<String, Map<String, Object>> topicProgress,
            Map<Long, Map<String, Object>> qProgress,
            int targetCount,
            boolean includeArchived) {

        List<Map<String, Object>> eligible = allQuestions.stream()
                .filter(q -> includeArchived || !"REMOVED_ARCHIVED".equals(q.get("syllabusStatus")))
                .collect(Collectors.toList());
        return scoreAndSelect40302010(eligible, topicProgress, qProgress, targetCount);
    }

    private static List<Map<String, Object>> scoreAndSelect40302010(
            List<Map<String, Object>> candidates,
            Map<String, Map<String, Object>> topicProgress,
            Map<Long, Map<String, Object>> qProgress,
            int count) {

        LocalDate today = LocalDate.now();
        List<Map<String, Object>> weakBucket = new ArrayList<>();
        List<Map<String, Object>> dueBucket = new ArrayList<>();
        List<Map<String, Object>> newBucket = new ArrayList<>();
        List<Map<String, Object>> strongBucket = new ArrayList<>();
        List<Map<String, Object>> midBucket = new ArrayList<>();

        List<Map<String, Object>> shuffled = new ArrayList<>(candidates);
        Collections.shuffle(shuffled);
        shuffled.sort(Comparator.comparingInt(q -> cooldownPenalty(asLong(q.get("id")), qProgress, today)));

        for (Map<String, Object> q : shuffled) {
            String topicKey = topicProgressKey(q);
            Map<String, Object> tp = topicProgress.get(topicKey);
            if (tp == null) {
                if ("NEWLY_ADDED".equals(q.get("syllabusStatus")) || "EXPANDED".equals(q.get("syllabusStatus"))) {
                    newBucket.add(0, q);
                } else {
                    newBucket.add(q);
                }
                continue;
            }
            int mastery = asInt(tp.get("mastery"));
            String nrStr = tp.get("nextReview") != null ? String.valueOf(tp.get("nextReview")) : null;
            boolean isDue = false;
            if (nrStr != null && !nrStr.equals("null")) {
                try {
                    isDue = !LocalDate.parse(nrStr).isAfter(today);
                } catch (Exception ignored) {}
            }
            if (mastery < 50) weakBucket.add(q);
            else if (isDue) dueBucket.add(q);
            else if (mastery >= 70) strongBucket.add(q);
            else midBucket.add(q);
        }

        int nWeak = (int) Math.round(count * 0.40);
        int nDue = (int) Math.round(count * 0.30);
        int nNew = (int) Math.round(count * 0.20);
        int nStrong = Math.max(0, count - nWeak - nDue - nNew);

        List<Map<String, Object>> picked = new ArrayList<>();
        Set<Long> seen = new HashSet<>();

        takeUnique(weakBucket, nWeak, seen, picked);
        takeUnique(dueBucket, nDue, seen, picked);
        takeUnique(newBucket, nNew, seen, picked);
        takeUnique(strongBucket, nStrong, seen, picked);

        takeUnique(weakBucket, count - picked.size(), seen, picked);
        takeUnique(dueBucket, count - picked.size(), seen, picked);
        takeUnique(midBucket, count - picked.size(), seen, picked);
        takeUnique(newBucket, count - picked.size(), seen, picked);
        takeUnique(strongBucket, count - picked.size(), seen, picked);

        return picked;
    }

    private static int cooldownPenalty(long qId, Map<Long, Map<String, Object>> qProgress, LocalDate today) {
        Map<String, Object> qp = qProgress.get(qId);
        if (qp == null) return 0;
        if (!Boolean.TRUE.equals(qp.get("lastCorrect"))) return 1;
        String lastStr = String.valueOf(qp.get("lastAttempted"));
        try {
            long days = ChronoUnit.DAYS.between(LocalDate.parse(lastStr), today);
            return days >= 7 ? 2 : 5;
        } catch (Exception e) {
            return 3;
        }
    }

    private static void takeUnique(List<Map<String, Object>> src, int limit, Set<Long> seen, List<Map<String, Object>> dest) {
        int added = 0;
        for (Map<String, Object> q : src) {
            if (added >= limit) break;
            long id = asLong(q.get("id"));
            if (seen.add(id)) {
                dest.add(q);
                added++;
            }
        }
    }

    private static List<Map<String, Object>> selectMistakeDrill(
            List<Map<String, Object>> allQuestions, Map<Long, Map<String, Object>> mistakes, int count) {
        Map<Long, Map<String, Object>> byId = indexById(allQuestions);
        List<Map<String, Object>> out = new ArrayList<>();
        List<Map<String, Object>> active = mistakes.values().stream()
                .filter(m -> !"MASTERED".equalsIgnoreCase(String.valueOf(m.get("status"))))
                .sorted(Comparator.comparing(m -> String.valueOf(m.get("status"))))
                .collect(Collectors.toList());
        for (Map<String, Object> m : active) {
            if (out.size() >= count) break;
            Map<String, Object> q = byId.get(asLong(m.get("questionId")));
            if (q != null) out.add(q);
        }
        return out;
    }

    private static List<Map<String, Object>> selectWeakTopicQuestions(
            List<Map<String, Object>> allQuestions,
            Map<String, Map<String, Object>> topicProgress,
            Map<Long, Map<String, Object>> qProgress,
            int count) {
        List<Map<String, Object>> weakPool = allQuestions.stream()
                .filter(q -> !"REMOVED_ARCHIVED".equals(q.get("syllabusStatus")))
                .filter(q -> {
                    Map<String, Object> tp = topicProgress.get(topicProgressKey(q));
                    return tp == null || asInt(tp.get("mastery")) < 55;
                })
                .collect(Collectors.toList());
        return scoreAndSelect40302010(weakPool, topicProgress, qProgress, count);
    }

    private static List<Map<String, Object>> selectDueRevisionQuestions(
            List<Map<String, Object>> allQuestions,
            Map<String, Map<String, Object>> topicProgress,
            int count) {
        LocalDate today = LocalDate.now();
        List<Map<String, Object>> duePool = allQuestions.stream()
                .filter(q -> !"REMOVED_ARCHIVED".equals(q.get("syllabusStatus")))
                .filter(q -> {
                    Map<String, Object> tp = topicProgress.get(topicProgressKey(q));
                    if (tp == null || tp.get("nextReview") == null) return false;
                    try {
                        return !LocalDate.parse(String.valueOf(tp.get("nextReview"))).isAfter(today);
                    } catch (Exception e) {
                        return false;
                    }
                })
                .collect(Collectors.toList());
        Collections.shuffle(duePool);
        return duePool.stream().limit(count).collect(Collectors.toList());
    }

    private static List<Map<String, Object>> selectNew2027Questions(
            List<Map<String, Object>> allQuestions, Map<Long, Map<String, Object>> qProgress, int count) {
        List<Map<String, Object>> pool = allQuestions.stream()
                .filter(q -> "NEWLY_ADDED".equals(q.get("syllabusStatus")) || "EXPANDED".equals(q.get("syllabusStatus")))
                .sorted(Comparator.comparingInt(q -> cooldownPenalty(asLong(q.get("id")), qProgress, LocalDate.now())))
                .collect(Collectors.toList());
        return pool.stream().limit(count).collect(Collectors.toList());
    }

    private static List<Map<String, Object>> selectCustomFiltered(
            List<Map<String, Object>> allQuestions, Map<Long, Map<String, Object>> qProgress, Map<String, String> params) {
        String topicId = params.getOrDefault("topicId", "");
        String subject = params.getOrDefault("subject", "");
        String section = params.getOrDefault("section", "");
        String qType = params.getOrDefault("type", "");
        String diff = params.getOrDefault("difficulty", "");
        int count = parseInt(params.get("count"), 20);
        boolean includeArchived = "true".equalsIgnoreCase(params.get("includeArchived"));

        List<Map<String, Object>> pool = allQuestions.stream()
                .filter(q -> includeArchived || !"REMOVED_ARCHIVED".equals(q.get("syllabusStatus")))
                .filter(q -> topicId.isEmpty() || topicId.equalsIgnoreCase(String.valueOf(q.get("syllabusTopicId"))))
                .filter(q -> subject.isEmpty() || subject.equalsIgnoreCase(String.valueOf(q.get("subject"))))
                .filter(q -> section.isEmpty() || section.equalsIgnoreCase(String.valueOf(q.get("section"))))
                .filter(q -> qType.isEmpty() || qType.equalsIgnoreCase(String.valueOf(q.get("type"))))
                .filter(q -> diff.isEmpty() || diff.equalsIgnoreCase(String.valueOf(q.get("difficulty"))))
                .sorted(Comparator.comparingInt(q -> cooldownPenalty(asLong(q.get("id")), qProgress, LocalDate.now())))
                .collect(Collectors.toList());
        return pool.stream().limit(count).collect(Collectors.toList());
    }

    private static void handleSubmit(HttpExchange exchange) throws IOException {
        String body = readBody(exchange.getRequestBody());
        Map<String, Object> sub = parseObject(body);
        String attemptId = String.valueOf(sub.getOrDefault("attemptId", "ATT-" + LocalDateTime.now().toString().replace(":", "-")));
        String mode = String.valueOf(sub.getOrDefault("mode", "STANDARD"));
        int timeUsed = sub.get("timeUsed") instanceof Number ? ((Number) sub.get("timeUsed")).intValue() : 0;

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> respList = (List<Map<String, Object>>) sub.getOrDefault("responses", Collections.emptyList());

        Map<Long, Map<String, Object>> qById = indexById(loadAllQuestions());
        Map<String, Map<String, Object>> topicProgress = loadTopicProgress();
        Map<Long, Map<String, Object>> qProgress = loadQuestionProgress();
        Map<Long, Map<String, Object>> mistakes = loadMistakes();

        double totalMarks = 0.0;
        double maxPossibleMarks = 0.0;
        int totalAttempted = 0;
        int totalCorrect = 0;
        int confidentCorrect = 0, confidentWrong = 0, guessCorrect = 0, guessWrong = 0;
        int fastCorrect = 0, slowCorrect = 0, fastWrong = 0, slowWrong = 0;

        // Marks-Leak & Topper-Split accumulators
        double negativeMarksLost = 0.0;
        double guessNegativeLost = 0.0;
        double confidentMarksSwing = 0.0;
        double natMsqMissedMarks = 0.0;
        int unattemptedHighValueCount = 0;
        int timeWastedSecondsOnWrong = 0;
        Map<String, double[]> topperBuckets = new LinkedHashMap<>(); // [earned, max, totalQ, attempted, correct, timeSec]

        Map<String, double[]> sectionScores = new LinkedHashMap<>();
        List<Map<String, Object>> qResults = new ArrayList<>();
        LocalDate today = LocalDate.now();

        for (Map<String, Object> r : respList) {
            long qId = asLong(r.get("questionId"));
            Map<String, Object> q = qById.get(qId);
            if (q == null) continue;

            Object userResp = r.get("userResponse");
            String confidence = String.valueOf(r.getOrDefault("confidence", "CONFIDENT")).toUpperCase();
            int timeSpentSec = asInt(r.get("timeSpentSeconds"));
            int expectedSec = q.get("estimatedTimeSeconds") instanceof Number ? ((Number) q.get("estimatedTimeSeconds")).intValue() : 90;
            boolean attempted = isAttempted(userResp);
            boolean correct = false;
            double marksAwarded = 0.0;
            double qMarks = q.get("marks") instanceof Number ? ((Number) q.get("marks")).doubleValue() : 1.0;
            maxPossibleMarks += qMarks;
            String qType = String.valueOf(q.get("type"));
            String secName = String.valueOf(q.getOrDefault("section", q.getOrDefault("subject", "General")));
            sectionScores.putIfAbsent(secName, new double[]{0.0, 0.0, 0.0, 0.0});

            String topKey = "General Aptitude".equalsIgnoreCase(secName) ? "General Aptitude"
                    : ("Engineering Mathematics".equalsIgnoreCase(secName) ? "Engineering Mathematics" : "Core Biotechnology");
            topperBuckets.putIfAbsent(topKey, new double[6]);
            String markKey = qMarks >= 2.0 ? "2-Mark Questions" : "1-Mark Questions";
            topperBuckets.putIfAbsent(markKey, new double[6]);
            topperBuckets.get(topKey)[1] += qMarks;
            topperBuckets.get(topKey)[2] += 1;
            topperBuckets.get(topKey)[5] += timeSpentSec;
            topperBuckets.get(markKey)[1] += qMarks;
            topperBuckets.get(markKey)[2] += 1;
            topperBuckets.get(markKey)[5] += timeSpentSec;

            @SuppressWarnings("unchecked")
            List<Object> qTags = q.get("tags") instanceof List ? (List<Object>) q.get("tags") : Collections.emptyList();
            boolean isMta = qTags.stream().anyMatch(t -> "MTA".equalsIgnoreCase(String.valueOf(t)));
            boolean isMultiKey = qTags.stream().anyMatch(t -> "MULTI_KEY".equalsIgnoreCase(String.valueOf(t)));
            String detectedRootCause = null;

            if (isMta) {
                if (attempted) {
                    totalAttempted++;
                    sectionScores.get(secName)[2]++;
                    topperBuckets.get(topKey)[3]++;
                    topperBuckets.get(markKey)[3]++;
                }
                correct = true;
                marksAwarded = qMarks;
                totalCorrect++;
                sectionScores.get(secName)[3]++;
                topperBuckets.get(topKey)[4]++;
                topperBuckets.get(markKey)[4]++;
                totalMarks += marksAwarded;
                sectionScores.get(secName)[0] += marksAwarded;
                topperBuckets.get(topKey)[0] += marksAwarded;
                topperBuckets.get(markKey)[0] += marksAwarded;
            } else if (attempted) {
                totalAttempted++;
                sectionScores.get(secName)[2]++;
                topperBuckets.get(topKey)[3]++;
                topperBuckets.get(markKey)[3]++;
                if ("MCQ".equalsIgnoreCase(qType)) {
                    if (isMultiKey) {
                        Set<Integer> exp = toIntSet(q.get("answer"));
                        Set<Integer> usr = toIntSet(userResp);
                        correct = usr.size() == 1 && exp.containsAll(usr);
                    } else {
                        correct = evalListAnswer(q.get("answer"), userResp);
                    }
                    marksAwarded = correct ? qMarks : -(qMarks / 3.0);
                } else if ("MSQ".equalsIgnoreCase(qType)) {
                    correct = evalListAnswer(q.get("answer"), userResp);
                    marksAwarded = correct ? qMarks : 0.0;
                } else if ("NAT".equalsIgnoreCase(qType)) {
                    correct = evalNatAnswer(q, userResp);
                    marksAwarded = correct ? qMarks : 0.0;
                }
                if (correct) {
                    totalCorrect++;
                    sectionScores.get(secName)[3]++;
                    topperBuckets.get(topKey)[4]++;
                    topperBuckets.get(markKey)[4]++;
                } else {
                    if (marksAwarded < 0) negativeMarksLost += (-marksAwarded);
                    if ("NAT".equalsIgnoreCase(qType) || "MSQ".equalsIgnoreCase(qType)) {
                        natMsqMissedMarks += qMarks;
                    }
                    if ("GUESS".equals(confidence) && marksAwarded < 0) {
                        guessNegativeLost += (-marksAwarded);
                    }
                    if ("CONFIDENT".equals(confidence)) {
                        confidentMarksSwing += qMarks + (marksAwarded < 0 ? -marksAwarded : 0.0);
                    }
                    if (timeSpentSec > expectedSec) {
                        timeWastedSecondsOnWrong += timeSpentSec;
                    }
                }
                totalMarks += marksAwarded;
                sectionScores.get(secName)[0] += marksAwarded;
                topperBuckets.get(topKey)[0] += marksAwarded;
                topperBuckets.get(markKey)[0] += marksAwarded;

                int delta;
                if ("GUESS".equals(confidence)) {
                    if (correct) { guessCorrect++; delta = 10; }
                    else { guessWrong++; delta = -10; }
                } else {
                    if (correct) { confidentCorrect++; delta = 20; }
                    else { confidentWrong++; delta = -25; }
                }

                // Speed vs accuracy quadrant telemetry
                boolean isSlow = timeSpentSec > expectedSec;
                if (timeSpentSec > 0) {
                    if (correct && !isSlow) fastCorrect++;
                    else if (correct) slowCorrect++;
                    else if (!isSlow) fastWrong++;
                    else slowWrong++;
                }

                updateTopicProgressRecord(topicProgress, q, delta, correct, today);
                Map<String, Object> qp = qProgress.getOrDefault(qId, new LinkedHashMap<>());
                qp.put("questionId", qId);
                qp.put("timesSeen", asInt(qp.get("timesSeen")) + 1);
                qp.put("timesCorrect", asInt(qp.get("timesCorrect")) + (correct ? 1 : 0));
                qp.put("lastCorrect", correct);
                qp.put("lastConfidence", confidence);
                qp.put("lastTimeSpentSeconds", timeSpentSec);
                qp.put("estimatedTimeSeconds", expectedSec);
                qp.put("lastAttempted", today.toString());
                qProgress.put(qId, qp);

                detectedRootCause = updateMistakeLifecycle(mistakes, q, userResp, correct, confidence, timeSpentSec, expectedSec, today);
            } else {
                if (qMarks >= 2.0) unattemptedHighValueCount++;
                if ("NAT".equalsIgnoreCase(qType) || "MSQ".equalsIgnoreCase(qType)) natMsqMissedMarks += qMarks;
            }
            sectionScores.get(secName)[1] += qMarks;

            Map<String, Object> qr = new LinkedHashMap<>();
            qr.put("question", q);
            qr.put("userResponse", userResp);
            qr.put("confidence", confidence);
            qr.put("timeSpentSeconds", timeSpentSec);
            qr.put("correct", correct);
            qr.put("marksAwarded", round2(marksAwarded));
            if (detectedRootCause != null) {
                qr.put("rootCause", detectedRootCause);
                Map<Long, Map<String, Object>> mLookup = mistakes;
                Map<String, Object> mEntry = mLookup.get(qId);
                if (mEntry != null) qr.put("rootCauseNote", mEntry.getOrDefault("rootCauseNote", ""));
            }
            qResults.add(qr);
        }

        totalMarks = round2(totalMarks);
        double accuracy = totalAttempted > 0 ? round1((double) totalCorrect / totalAttempted * 100.0) : 0.0;
        double normalizedPct = maxPossibleMarks > 0 ? round1((totalMarks / maxPossibleMarks) * 100.0) : 0.0;

        // Build Marks-Leak Diagnostics
        List<String> leakRecs = new ArrayList<>();
        if (guessNegativeLost >= 0.66) {
            leakRecs.add("Avoid low-confidence MCQ guesses: skipping uncertain guesses recovers +" + round2(guessNegativeLost) + " marks.");
        }
        if (confidentWrong >= 2) {
            leakRecs.add("Eliminate Illusion-of-Competence misses (" + confidentWrong + " confident wrong = " + round2(confidentMarksSwing) + "M swing): verify boundary conditions & NOT keywords.");
        }
        if (natMsqMissedMarks >= 4.0) {
            leakRecs.add("Zero-negative NAT/MSQ gap: " + round2(natMsqMissedMarks) + " marks left on non-negative questions. Drill NAT Speed Mode.");
        }
        if (slowWrong > 0) {
            leakRecs.add("Cap stuck problems at 120s: " + slowWrong + " slow wrong attempts burned " + Math.round(timeWastedSecondsOnWrong / 60.0) + " min.");
        }
        if (leakRecs.isEmpty()) leakRecs.add("Strong mark discipline! Focus on converting remaining 2M NAT accuracy to push AIR-1 consistency.");

        Map<String, Object> marksLeak = new LinkedHashMap<>();
        marksLeak.put("negativeMarksLost", round2(negativeMarksLost));
        marksLeak.put("guessNegativeLost", round2(guessNegativeLost));
        marksLeak.put("confidentMarksSwing", round2(confidentMarksSwing));
        marksLeak.put("natMsqMissedMarks", round2(natMsqMissedMarks));
        marksLeak.put("slowWrongCount", slowWrong);
        marksLeak.put("timeWastedSecondsOnWrong", timeWastedSecondsOnWrong);
        marksLeak.put("unattemptedHighValueCount", unattemptedHighValueCount);
        marksLeak.put("projectedCleanSkipScore", round2(totalMarks + guessNegativeLost));
        marksLeak.put("projectedRecoveryScore", round2(Math.min(maxPossibleMarks, totalMarks + negativeMarksLost + confidentMarksSwing * 0.5)));
        marksLeak.put("recommendations", leakRecs);

        // Build Topper-Split Comparison (Target AIR-100 / AIR-1 benchmark targets per band)
        List<Map<String, Object>> topperSplit = new ArrayList<>();
        for (Map.Entry<String, double[]> e : topperBuckets.entrySet()) {
            String bName = e.getKey();
            double[] d = e.getValue();
            if (d[2] <= 0) continue;
            double uAcc = d[3] > 0 ? round1(d[4] * 100.0 / d[3]) : 0.0;
            double uScorePct = d[1] > 0 ? round1(d[0] * 100.0 / d[1]) : 0.0;
            int uAvgSec = d[2] > 0 ? (int) Math.round(d[5] / d[2]) : 0;

            double tAcc = "General Aptitude".equals(bName) ? 88.0 : ("Engineering Mathematics".equals(bName) ? 85.0 : ("1-Mark Questions".equals(bName) ? 86.0 : 80.0));
            double tScorePct = "General Aptitude".equals(bName) ? 85.0 : ("Engineering Mathematics".equals(bName) ? 80.0 : ("1-Mark Questions".equals(bName) ? 82.0 : 76.0));
            int tAvgSec = "General Aptitude".equals(bName) ? 75 : ("Engineering Mathematics".equals(bName) ? 110 : ("1-Mark Questions".equals(bName) ? 65 : 115));

            String paceStatus = (uAcc >= tAcc && uScorePct >= tScorePct - 5.0) ? "AIR-1 PACE"
                    : (uScorePct >= tScorePct - 18.0 ? "ON TRACK" : "LEAK ZONE");

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("bucket", bName);
            row.put("totalQuestions", (int) d[2]);
            row.put("userAccuracy", uAcc);
            row.put("targetAccuracy", tAcc);
            row.put("userAvgSec", uAvgSec);
            row.put("targetAvgSec", tAvgSec);
            row.put("userScorePct", uScorePct);
            row.put("targetScorePct", tScorePct);
            row.put("marksEarned", round2(d[0]));
            row.put("maxMarks", round2(d[1]));
            row.put("status", paceStatus);
            topperSplit.add(row);
        }

        Map<String, Object> sectionBreakdown = new LinkedHashMap<>();
        for (Map.Entry<String, double[]> e : sectionScores.entrySet()) {
            double[] d = e.getValue();
            sectionBreakdown.put(e.getKey(), Map.of(
                    "marksEarned", round2(d[0]),
                    "maxMarks", round2(d[1]),
                    "attempted", (int) d[2],
                    "correct", (int) d[3]
            ));
        }

        Map<String, Object> attemptRec = new LinkedHashMap<>();
        attemptRec.put("attemptId", attemptId);
        attemptRec.put("mode", mode);
        attemptRec.put("date", LocalDateTime.now().toString());
        attemptRec.put("totalMarks", totalMarks);
        attemptRec.put("maxMarks", round2(maxPossibleMarks));
        attemptRec.put("normalizedPercent", normalizedPct);
        attemptRec.put("totalAttempted", totalAttempted);
        attemptRec.put("totalCorrect", totalCorrect);
        attemptRec.put("accuracy", accuracy);
        attemptRec.put("timeUsed", timeUsed);
        attemptRec.put("calibration", Map.of(
                "confidentCorrect", confidentCorrect,
                "confidentWrong", confidentWrong,
                "guessCorrect", guessCorrect,
                "guessWrong", guessWrong
        ));
        attemptRec.put("speedQuadrant", Map.of(
                "fastCorrect", fastCorrect,
                "slowCorrect", slowCorrect,
                "fastWrong", fastWrong,
                "slowWrong", slowWrong
        ));
        attemptRec.put("marksLeak", marksLeak);
        attemptRec.put("topperSplit", topperSplit);
        attemptRec.put("sectionBreakdown", sectionBreakdown);

        String safeId = attemptId.replaceAll("[^a-zA-Z0-9._-]", "_");
        Files.writeString(ATTEMPTS_DIR.resolve(safeId + ".json"), toJson(attemptRec), StandardCharsets.UTF_8);
        saveTopicProgress(topicProgress);
        saveQuestionProgress(qProgress);
        saveMistakes(mistakes);

        // Clean draft after completion
        Files.deleteIfExists(DRAFTS_DIR.resolve("active.json"));
        Files.deleteIfExists(DRAFTS_DIR.resolve(safeId + ".json"));

        Map<String, Object> evalResult = new LinkedHashMap<>(attemptRec);
        evalResult.put("questionResults", qResults);
        sendText(exchange, 200, toJson(evalResult), "application/json");
    }

    private static void updateTopicProgressRecord(
            Map<String, Map<String, Object>> topicProgress,
            Map<String, Object> q,
            int delta,
            boolean isCorrect,
            LocalDate today) {

        String key = topicProgressKey(q);
        Map<String, Object> tp = topicProgress.getOrDefault(key, new LinkedHashMap<>());
        tp.put("syllabusTopicId", String.valueOf(q.getOrDefault("syllabusTopicId", "")));
        tp.put("section", String.valueOf(q.getOrDefault("section", "")));
        tp.put("subject", String.valueOf(q.getOrDefault("subject", "")));
        tp.put("topic", String.valueOf(q.getOrDefault("topic", "")));

        int prevTested = asInt(tp.get("timesTested"));
        int prevCorrect = asInt(tp.get("timesCorrect"));
        int newTested = prevTested + 1;
        int newCorrect = prevCorrect + (isCorrect ? 1 : 0);
        double accuracy = round1((double) newCorrect / newTested * 100.0);

        int prevMastery = tp.containsKey("mastery") ? asInt(tp.get("mastery")) : 50;
        int mastery = Math.max(0, Math.min(100, prevMastery + delta));

        int streak = asInt(tp.get("streak"));
        if (isCorrect && delta >= 15) streak = Math.min(SPACED_INTERVALS_DAYS.length - 1, streak + 1);
        else if (!isCorrect) streak = 0;

        int intervalDays = SPACED_INTERVALS_DAYS[streak];
        LocalDate nextRev = today.plusDays(intervalDays);

        String status = mastery < 50 ? "WEAK" : (mastery < 75 ? "MODERATE" : "STRONG");
        int priority = mastery < 40 ? 1 : (mastery < 65 ? 2 : 3);

        tp.put("timesTested", newTested);
        tp.put("timesCorrect", newCorrect);
        tp.put("accuracy", accuracy);
        tp.put("mastery", mastery);
        tp.put("streak", streak);
        tp.put("intervalDays", intervalDays);
        tp.put("lastReviewed", today.toString());
        tp.put("nextReview", nextRev.toString());
        tp.put("status", status);
        tp.put("revisionPriority", priority);
        topicProgress.put(key, tp);
    }

    private static String updateMistakeLifecycle(
            Map<Long, Map<String, Object>> mistakes,
            Map<String, Object> q,
            Object userResp,
            boolean isCorrect,
            String confidence,
            int timeSpentSec,
            int expectedSec,
            LocalDate today) {

        long qId = asLong(q.get("id"));
        Map<String, Object> m = mistakes.get(qId);
        if (!isCorrect) {
            if (m == null) {
                m = new LinkedHashMap<>();
                m.put("questionId", qId);
                m.put("questionCode", q.get("questionCode"));
                m.put("syllabusTopicId", q.get("syllabusTopicId"));
                m.put("subject", q.get("subject"));
                m.put("topic", q.get("topic"));
            }
            String qType = String.valueOf(q.getOrDefault("type", "MCQ"));
            String rootCause;
            if ("GUESS".equals(confidence)) {
                rootCause = "GUESS_TRAP";
            } else if ("NAT".equalsIgnoreCase(qType)) {
                rootCause = (timeSpentSec > 0 && timeSpentSec <= expectedSec) ? "SILLY_CALC_ERROR" : "UNIT_SIGN_TRAP";
            } else if (timeSpentSec > 0 && timeSpentSec <= Math.max(25, expectedSec / 2)) {
                rootCause = "TIME_PRESSURE";
            } else if (q.get("formulas") instanceof List && !((List<?>) q.get("formulas")).isEmpty() && !"MSQ".equalsIgnoreCase(qType)) {
                rootCause = "FORMULA_FORGOT";
            } else {
                rootCause = "CONCEPT_GAP";
            }
            // Keep manual override if previously tagged intentionally
            if (Boolean.TRUE.equals(m.get("manualRootCause"))) {
                rootCause = String.valueOf(m.getOrDefault("rootCause", rootCause));
            }
            m.put("yourAnswer", userResp);
            m.put("correctAnswer", q.get("answer"));
            m.put("confidence", confidence);
            m.put("rootCause", rootCause);
            m.put("mistakeCategory", rootCause);
            m.putIfAbsent("rootCauseNote", "");
            m.put("date", today.toString());
            m.put("status", "ACTIVE");
            m.put("timesCorrected", 0);
            m.put("mistakeCount", asInt(m.get("mistakeCount")) + 1);
            mistakes.put(qId, m);
            return rootCause;
        } else if (m != null && !"MASTERED".equalsIgnoreCase(String.valueOf(m.get("status")))) {
            int tc = asInt(m.get("timesCorrected")) + 1;
            m.put("timesCorrected", tc);
            m.put("lastCorrectedDate", today.toString());
            m.put("status", tc >= 2 ? "MASTERED" : "REVIEW");
        }
        return null;
    }

    private static List<Map<String, Object>> loadAllAttemptsList() throws IOException {
        List<Map<String, Object>> attempts = new ArrayList<>();
        if (Files.exists(ATTEMPTS_DIR)) {
            List<Path> files = Files.walk(ATTEMPTS_DIR)
                    .filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".json"))
                    .collect(Collectors.toList());
            for (Path p : files) {
                try {
                    attempts.add(parseObject(Files.readString(p, StandardCharsets.UTF_8)));
                } catch (Exception ignored) {}
            }
        }
        attempts.sort((a, b) -> String.valueOf(b.get("date")).compareTo(String.valueOf(a.get("date"))));
        return attempts;
    }

    private static void handleGetAttempts(HttpExchange exchange) throws IOException {
        sendText(exchange, 200, toJson(loadAllAttemptsList()), "application/json");
    }

    private static void handleGetSyllabus(HttpExchange exchange) throws IOException {
        Path file = SYLLABUS_DIR.resolve("gate-bt-2027.json");
        if (!Files.exists(file)) {
            sendText(exchange, 404, "{\"error\":\"GATE BT 2027 syllabus JSON not found\"}", "application/json");
            return;
        }
        Map<String, Object> syl = parseObject(Files.readString(file, StandardCharsets.UTF_8));
        List<Map<String, Object>> allQuestions = loadAllQuestions();
        Map<String, Map<String, Object>> topicProgress = loadTopicProgress();
        Map<String, List<Map<String, Object>>> qByTopic = allQuestions.stream()
                .collect(Collectors.groupingBy(q -> String.valueOf(q.get("syllabusTopicId"))));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> sections = (List<Map<String, Object>>) syl.get("sections");
        if (sections != null) {
            for (Map<String, Object> sec : sections) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> subjects = (List<Map<String, Object>>) sec.get("subjects");
                for (Map<String, Object> subj : subjects) {
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> chapters = (List<Map<String, Object>>) subj.get("chapters");
                    for (Map<String, Object> chap : chapters) {
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> topics = (List<Map<String, Object>>) chap.get("topics");
                        for (Map<String, Object> top : topics) {
                            String tid = String.valueOf(top.get("id"));
                            List<Map<String, Object>> tq = qByTopic.getOrDefault(tid, Collections.emptyList());
                            long pyqCount = tq.stream().filter(q -> "OFFICIAL_PYQ".equals(q.get("questionOrigin"))).count();
                            top.put("questionCount", tq.size());
                            top.put("pyqCount", pyqCount);
                            top.put("originalCount", tq.size() - pyqCount);
                            Map<String, Object> tp = topicProgress.get(tid);
                            if (tp != null) top.put("progress", tp);
                        }
                    }
                }
            }
        }
        sendText(exchange, 200, toJson(syl), "application/json");
    }

    private static void handleGetPyq(HttpExchange exchange, Map<String, String> params) throws IOException {
        List<Map<String, Object>> pyqs = loadAllQuestions().stream()
                .filter(q -> "OFFICIAL_PYQ".equals(q.get("questionOrigin")))
                .collect(Collectors.toList());

        String yearFilter = params.getOrDefault("year", "");
        String secFilter = params.getOrDefault("section", "");
        String subjFilter = params.getOrDefault("subject", "");
        String typeFilter = params.getOrDefault("type", "");
        String marksFilter = params.getOrDefault("marks", "");
        String statusFilter = params.getOrDefault("syllabusStatus", "");
        String search = params.getOrDefault("search", "").toLowerCase().trim();

        List<Map<String, Object>> filtered = pyqs.stream()
                .filter(q -> yearFilter.isEmpty() || yearFilter.equals(String.valueOf(q.get("year"))))
                .filter(q -> secFilter.isEmpty() || secFilter.equalsIgnoreCase(String.valueOf(q.get("section"))))
                .filter(q -> subjFilter.isEmpty() || subjFilter.equalsIgnoreCase(String.valueOf(q.get("subject"))))
                .filter(q -> typeFilter.isEmpty() || typeFilter.equalsIgnoreCase(String.valueOf(q.get("type"))))
                .filter(q -> marksFilter.isEmpty() || marksFilter.equals(String.valueOf(q.get("marks"))))
                .filter(q -> statusFilter.isEmpty() || statusFilter.equalsIgnoreCase(String.valueOf(q.get("syllabusStatus"))))
                .filter(q -> search.isEmpty()
                        || String.valueOf(q.get("question")).toLowerCase().contains(search)
                        || String.valueOf(q.get("topic")).toLowerCase().contains(search)
                        || String.valueOf(q.get("questionCode")).toLowerCase().contains(search))
                .sorted(Comparator
                        .comparingInt((Map<String, Object> q) -> -asInt(q.get("year")))
                        .thenComparingInt(q -> extractQNum(String.valueOf(q.get("originalQuestionNumber")))))
                .collect(Collectors.toList());

        List<Integer> yrs = pyqs.stream().map(q -> asInt(q.get("year"))).filter(y -> y > 0).distinct()
                .sorted(Comparator.reverseOrder()).collect(Collectors.toList());

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("totalVerifiedCorpus", pyqs.size());
        resp.put("filteredCount", filtered.size());
        resp.put("yearsAvailable", yrs);
        resp.put("collectionStatusNote", "Tracked by year in docs/PYQ_COLLECTION_REPORT.md");
        resp.put("questions", filtered);
        sendText(exchange, 200, toJson(resp), "application/json");
    }

    private static void handleGetMistakes(HttpExchange exchange, Map<String, String> params) throws IOException {
        Map<Long, Map<String, Object>> mistakes = loadMistakes();
        Map<Long, Map<String, Object>> qById = indexById(loadAllQuestions());
        String statusFilter = params.getOrDefault("status", "");
        String rootCauseFilter = params.getOrDefault("rootCause", "");

        List<Map<String, Object>> enriched = new ArrayList<>();
        for (Map<String, Object> m : mistakes.values()) {
            if (!statusFilter.isEmpty() && !statusFilter.equalsIgnoreCase(String.valueOf(m.get("status")))) continue;
            String rc = String.valueOf(m.getOrDefault("rootCause", m.getOrDefault("mistakeCategory", "CONCEPT_GAP")));
            if (!rootCauseFilter.isEmpty() && !rootCauseFilter.equalsIgnoreCase(rc)) continue;
            Map<String, Object> item = new LinkedHashMap<>(m);
            item.putIfAbsent("rootCause", rc);
            item.putIfAbsent("rootCauseNote", "");
            Map<String, Object> q = qById.get(asLong(m.get("questionId")));
            if (q != null) {
                item.put("questionText", q.get("question"));
                item.put("options", q.get("options"));
                item.put("explanation", q.get("explanation"));
                item.put("formulas", q.get("formulas"));
                item.put("type", q.get("type"));
                item.put("acceptedRange", q.get("acceptedRange"));
                item.put("imageUrl", q.get("imageUrl"));
            }
            enriched.add(item);
        }
        enriched.sort((a, b) -> String.valueOf(b.get("date")).compareTo(String.valueOf(a.get("date"))));
        sendText(exchange, 200, toJson(enriched), "application/json");
    }

    private static void handleExportMistakesCsv(HttpExchange exchange) throws IOException {
        Map<Long, Map<String, Object>> mistakes = loadMistakes();
        Map<Long, Map<String, Object>> qById = indexById(loadAllQuestions());
        StringBuilder csv = new StringBuilder();
        csv.append("QuestionCode,Status,RootCause,FixNote,Subject,Topic,Front_Question,Back_CorrectAndExplanation,Tags\n");
        for (Map<String, Object> m : mistakes.values()) {
            Map<String, Object> q = qById.get(asLong(m.get("questionId")));
            if (q == null) continue;
            String code = String.valueOf(q.getOrDefault("questionCode", m.get("questionId")));
            String rc = String.valueOf(m.getOrDefault("rootCause", m.getOrDefault("mistakeCategory", "CONCEPT_GAP")));
            String note = String.valueOf(m.getOrDefault("rootCauseNote", "")).replace("\n", " ");
            String front = String.valueOf(q.getOrDefault("question", "")).replace("\n", " | ");
            String back = "Correct: " + q.get("answer") + " || Explanation: " + q.getOrDefault("explanation", "");
            String tags = "BioQuest " + m.getOrDefault("status", "") + " " + rc + " " + q.getOrDefault("syllabusTopicId", "");
            csv.append(csvCell(code)).append(",")
               .append(csvCell(String.valueOf(m.getOrDefault("status", "")))).append(",")
               .append(csvCell(rc)).append(",")
               .append(csvCell(note)).append(",")
               .append(csvCell(String.valueOf(q.getOrDefault("subject", "")))).append(",")
               .append(csvCell(String.valueOf(q.getOrDefault("topic", "")))).append(",")
               .append(csvCell(front)).append(",")
               .append(csvCell(back)).append(",")
               .append(csvCell(tags)).append("\n");
        }
        byte[] bytes = csv.toString().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/csv; charset=utf-8");
        exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"bioquest-gate-bt-mistakes.csv\"");
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String csvCell(String s) {
        return "\"" + (s == null ? "" : s.replace("\"", "\"\"")) + "\"";
    }

    private static void handleTagMistake(HttpExchange exchange, String path) throws IOException {
        String idStr = path.substring("/api/mistakes/".length(), path.length() - "/tag".length());
        long qId = Long.parseLong(idStr);
        Map<String, Object> req = parseObject(readBody(exchange.getRequestBody()));
        String rootCause = String.valueOf(req.getOrDefault("rootCause", "CONCEPT_GAP")).trim().toUpperCase();
        String note = String.valueOf(req.getOrDefault("note", "")).trim();

        Map<Long, Map<String, Object>> mistakes = loadMistakes();
        Map<String, Object> m = mistakes.get(qId);
        if (m == null) {
            Map<String, Object> q = indexById(loadAllQuestions()).get(qId);
            if (q == null) {
                sendText(exchange, 404, "{\"error\":\"Mistake/Question not found\"}", "application/json");
                return;
            }
            m = new LinkedHashMap<>();
            m.put("questionId", qId);
            m.put("questionCode", q.get("questionCode"));
            m.put("syllabusTopicId", q.get("syllabusTopicId"));
            m.put("subject", q.get("subject"));
            m.put("topic", q.get("topic"));
            m.put("correctAnswer", q.get("answer"));
            m.put("date", LocalDate.now().toString());
            m.put("status", "ACTIVE");
            m.put("timesCorrected", 0);
            m.put("mistakeCount", 1);
        }
        m.put("rootCause", rootCause);
        m.put("mistakeCategory", rootCause);
        m.put("manualRootCause", true);
        if (req.containsKey("note")) {
            m.put("rootCauseNote", note);
        }
        mistakes.put(qId, m);
        saveMistakes(mistakes);
        sendText(exchange, 200, toJson(m), "application/json");
    }

    private static void handleResolveMistake(HttpExchange exchange, String path) throws IOException {
        String idStr = path.substring("/api/mistakes/".length(), path.length() - "/resolve".length());
        long qId = Long.parseLong(idStr);
        Map<Long, Map<String, Object>> mistakes = loadMistakes();
        Map<String, Object> m = mistakes.get(qId);
        if (m == null) {
            sendText(exchange, 404, "{\"error\":\"Mistake not found\"}", "application/json");
            return;
        }
        m.put("status", "MASTERED");
        m.put("timesCorrected", Math.max(2, asInt(m.get("timesCorrected"))));
        m.put("lastCorrectedDate", LocalDate.now().toString());
        saveMistakes(mistakes);
        sendText(exchange, 200, toJson(m), "application/json");
    }

    private static void handleGetAnalytics(HttpExchange exchange) throws IOException {
        List<Map<String, Object>> allQuestions = loadAllQuestions();
        Map<String, Map<String, Object>> topicProgress = loadTopicProgress();
        Map<Long, Map<String, Object>> qProgress = loadQuestionProgress();
        Map<Long, Map<String, Object>> mistakes = loadMistakes();
        List<Map<String, Object>> attempts = loadAllAttemptsList();

        long activeMistakes = mistakes.values().stream().filter(m -> "ACTIVE".equals(m.get("status"))).count();
        long reviewMistakes = mistakes.values().stream().filter(m -> "REVIEW".equals(m.get("status"))).count();
        long masteredMistakes = mistakes.values().stream().filter(m -> "MASTERED".equals(m.get("status"))).count();

        double avgMastery = topicProgress.isEmpty() ? 0.0
                : topicProgress.values().stream().mapToInt(tp -> asInt(tp.get("mastery"))).average().orElse(0.0);

        long weakCount = topicProgress.values().stream().filter(tp -> asInt(tp.get("mastery")) < 50).count();
        long strongCount = topicProgress.values().stream().filter(tp -> asInt(tp.get("mastery")) >= 75).count();

        Map<String, List<Integer>> secMasteries = new LinkedHashMap<>();
        for (Map<String, Object> tp : topicProgress.values()) {
            String sec = String.valueOf(tp.getOrDefault("section", "General"));
            secMasteries.computeIfAbsent(sec, k -> new ArrayList<>()).add(asInt(tp.get("mastery")));
        }
        Map<String, Object> sectionReadiness = new LinkedHashMap<>();
        for (Map.Entry<String, List<Integer>> e : secMasteries.entrySet()) {
            double avg = e.getValue().stream().mapToInt(Integer::intValue).average().orElse(0.0);
            sectionReadiness.put(e.getKey(), round1(avg));
        }

        List<Map<String, Object>> weakTopics = topicProgress.values().stream()
                .filter(tp -> asInt(tp.get("mastery")) < 60)
                .sorted(Comparator.comparingInt(tp -> asInt(tp.get("mastery"))))
                .limit(12)
                .collect(Collectors.toList());

        Map<String, Long> mistakeCategories = mistakes.values().stream()
                .collect(Collectors.groupingBy(m -> String.valueOf(m.getOrDefault("rootCause", m.getOrDefault("mistakeCategory", "CONCEPT_GAP"))), Collectors.counting()));
        Map<String, Long> rootCauseBreakdown = new LinkedHashMap<>();
        for (String rc : List.of("CONCEPT_GAP", "FORMULA_FORGOT", "UNIT_SIGN_TRAP", "SILLY_CALC_ERROR", "GUESS_TRAP", "TIME_PRESSURE")) {
            rootCauseBreakdown.put(rc, mistakeCategories.getOrDefault(rc, 0L));
        }
        mistakeCategories.forEach((k, v) -> rootCauseBreakdown.putIfAbsent(k, v));

        // Aggregate cumulative calibration + speed quadrant + trend + marks leak across saved attempts
        int cCor = 0, cWrg = 0, gCor = 0, gWrg = 0;
        int fCor = 0, sCor = 0, fWrg = 0, sWrg = 0;
        double cumNegLost = 0.0, cumGuessNeg = 0.0;
        List<Map<String, Object>> trend = new ArrayList<>();
        List<Map<String, Object>> chronoAttempts = new ArrayList<>(attempts);
        Collections.reverse(chronoAttempts);
        for (Map<String, Object> att : chronoAttempts) {
            Object calObj = att.get("calibration");
            if (calObj instanceof Map) {
                Map<?, ?> cal = (Map<?, ?>) calObj;
                cCor += asInt(cal.get("confidentCorrect"));
                cWrg += asInt(cal.get("confidentWrong"));
                gCor += asInt(cal.get("guessCorrect"));
                gWrg += asInt(cal.get("guessWrong"));
            }
            Object spObj = att.get("speedQuadrant");
            if (spObj instanceof Map) {
                Map<?, ?> sp = (Map<?, ?>) spObj;
                fCor += asInt(sp.get("fastCorrect"));
                sCor += asInt(sp.get("slowCorrect"));
                fWrg += asInt(sp.get("fastWrong"));
                sWrg += asInt(sp.get("slowWrong"));
            }
            Object mlObj = att.get("marksLeak");
            if (mlObj instanceof Map) {
                Map<?, ?> ml = (Map<?, ?>) mlObj;
                if (ml.get("negativeMarksLost") instanceof Number) cumNegLost += ((Number) ml.get("negativeMarksLost")).doubleValue();
                if (ml.get("guessNegativeLost") instanceof Number) cumGuessNeg += ((Number) ml.get("guessNegativeLost")).doubleValue();
            }
            trend.add(Map.of(
                    "attemptId", String.valueOf(att.get("attemptId")),
                    "date", String.valueOf(att.get("date")),
                    "accuracy", att.getOrDefault("accuracy", 0),
                    "normalizedPercent", att.getOrDefault("normalizedPercent", 0),
                    "totalMarks", att.getOrDefault("totalMarks", 0)
            ));
        }
        int totalConfident = cCor + cWrg;
        double illusionPct = totalConfident > 0 ? round1((double) cWrg / totalConfident * 100.0) : 0.0;

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("totalBankQuestions", allQuestions.size());
        res.put("verifiedPyqCount", allQuestions.stream().filter(q -> "OFFICIAL_PYQ".equals(q.get("questionOrigin"))).count());
        res.put("originalQuestionCount", allQuestions.stream().filter(q -> "ORIGINAL_GATE_2027".equals(q.get("questionOrigin"))).count());
        res.put("uniqueQuestionsAttempted", qProgress.size());
        res.put("topicsTracked", topicProgress.size());
        res.put("averageMastery", round1(avgMastery));
        res.put("weakTopicsCount", weakCount);
        res.put("strongTopicsCount", strongCount);
        res.put("mistakeSummary", Map.of("ACTIVE", activeMistakes, "REVIEW", reviewMistakes, "MASTERED", masteredMistakes));
        res.put("mistakeCategories", mistakeCategories);
        res.put("rootCauseBreakdown", rootCauseBreakdown);
        res.put("cumulativeMarksLeak", Map.of(
                "totalNegativeMarksLost", round2(cumNegLost),
                "totalGuessNegativeLost", round2(cumGuessNeg),
                "avgNegativeLostPerAttempt", attempts.isEmpty() ? 0.0 : round2(cumNegLost / attempts.size())
        ));
        res.put("calibrationSummary", Map.of(
                "confidentCorrect", cCor,
                "confidentWrong", cWrg,
                "guessCorrect", gCor,
                "guessWrong", gWrg,
                "illusionOfCompetencePercent", illusionPct
        ));
        res.put("speedQuadrant", Map.of(
                "fastCorrect", fCor,
                "slowCorrect", sCor,
                "fastWrong", fWrg,
                "slowWrong", sWrg
        ));
        res.put("scoreTrend", trend);
        res.put("sectionReadiness", sectionReadiness);
        res.put("weakTopics", weakTopics);
        res.put("readinessBandNote", "GATE BT readiness summarizes practiced mastery, time efficiency, and calibration; it is not an official AIR guarantee.");
        sendText(exchange, 200, toJson(res), "application/json");
    }

    private static void handleGetPlanner(HttpExchange exchange) throws IOException {
        Map<String, Map<String, Object>> topicProgress = loadTopicProgress();
        List<Map<String, Object>> allQuestions = loadAllQuestions();
        LocalDate today = LocalDate.now();

        Map<String, Map<String, Object>> catalog = new LinkedHashMap<>();
        for (Map<String, Object> q : allQuestions) {
            if ("REMOVED_ARCHIVED".equals(q.get("syllabusStatus"))) continue;
            String tid = topicProgressKey(q);
            catalog.putIfAbsent(tid, new LinkedHashMap<>(Map.of(
                    "syllabusTopicId", tid,
                    "section", String.valueOf(q.getOrDefault("section", "")),
                    "subject", String.valueOf(q.getOrDefault("subject", "")),
                    "topic", String.valueOf(q.getOrDefault("topic", "")),
                    "syllabusStatus", String.valueOf(q.getOrDefault("syllabusStatus", "RETAINED"))
            )));
        }

        List<Map<String, Object>> nextRecommendations = new ArrayList<>();
        List<Map<String, Object>> dueToday = new ArrayList<>();

        for (Map<String, Object> meta : catalog.values()) {
            String tid = String.valueOf(meta.get("syllabusTopicId"));
            Map<String, Object> tp = topicProgress.get(tid);
            double score = 0;
            String reason;
            int mastery = 0;
            String status = "UNSTARTED";
            String nextRev = today.toString();

            if (tp == null) {
                score = "NEWLY_ADDED".equals(meta.get("syllabusStatus")) ? 95 : ("EXPANDED".equals(meta.get("syllabusStatus")) ? 82 : 68);
                reason = "NEWLY_ADDED".equals(meta.get("syllabusStatus"))
                        ? "High-priority new GATE BT 2027 addition not yet practiced"
                        : "Unpracticed GATE BT 2027 curriculum topic";
            } else {
                mastery = asInt(tp.get("mastery"));
                status = String.valueOf(tp.get("status"));
                nextRev = String.valueOf(tp.get("nextReview"));
                boolean isDue = false;
                try { isDue = !LocalDate.parse(nextRev).isAfter(today); } catch (Exception ignored) {}
                if (isDue) {
                    dueToday.add(tp);
                    score += 55;
                }
                score += (100 - mastery) * 0.7;
                reason = mastery < 50 ? "Weak conceptual mastery (" + mastery + "/100)"
                        : (isDue ? "Scheduled spaced-repetition review due today" : "Consolidation & retention maintenance");
            }

            Map<String, Object> rec = new LinkedHashMap<>(meta);
            rec.put("mastery", mastery);
            rec.put("status", status);
            rec.put("nextReview", nextRev);
            rec.put("priorityScore", round1(score));
            rec.put("reason", reason);
            nextRecommendations.add(rec);
        }

        nextRecommendations.sort((a, b) -> Double.compare(
                ((Number) b.get("priorityScore")).doubleValue(),
                ((Number) a.get("priorityScore")).doubleValue()
        ));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("today", today.toString());
        out.put("spacedIntervalsDays", List.of(1, 2, 7, 21, 45));
        out.put("dueTodayCount", dueToday.size());
        out.put("dueTodayTopics", dueToday);
        out.put("topStudyRecommendations", nextRecommendations.stream().limit(15).collect(Collectors.toList()));
        sendText(exchange, 200, toJson(out), "application/json");
    }

    private static void handleGetResources(HttpExchange exchange) throws IOException {
        List<Map<String, Object>> allQuestions = loadAllQuestions();
        List<Map<String, Object>> formulaList = new ArrayList<>();
        Set<String> seenFormulas = new HashSet<>();
        for (Map<String, Object> q : allQuestions) {
            if ("REMOVED_ARCHIVED".equals(q.get("syllabusStatus"))) continue;
            Object flObj = q.get("formulas");
            if (flObj instanceof List) {
                for (Object f : (List<?>) flObj) {
                    String fStr = String.valueOf(f).trim();
                    if (!fStr.isEmpty() && seenFormulas.add(fStr)) {
                        formulaList.add(Map.of(
                                "formula", fStr,
                                "section", String.valueOf(q.getOrDefault("section", "")),
                                "subject", String.valueOf(q.getOrDefault("subject", "")),
                                "topic", String.valueOf(q.getOrDefault("topic", "")),
                                "syllabusTopicId", String.valueOf(q.getOrDefault("syllabusTopicId", "")),
                                "sourceCode", String.valueOf(q.getOrDefault("questionCode", ""))
                        ));
                    }
                }
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("formulaCount", formulaList.size());
        out.put("formulas", formulaList);
        out.put("gate2027Shifts", List.of(
                Map.of("title", "Removed Legacy Section 4 Topics", "detail", "Classical material/energy balances, degree of reduction, thermodynamics, Raoult's law, heat transfer LMTD, and kLa fluid transport moved to Archived status for 2027."),
                Map.of("title", "Section 1 Mathematics Additions (~13 Marks Target)", "detail", "Added Gradient, Divergence, Curl (vector calculus) and Bayesian Statistics (Bayes theorem, conjugate priors, posterior inference)."),
                Map.of("title", "Section 2 Microbiology & Immunology Expansions", "detail", "Explicitly covers History of Microbiology, Archaea vs Gram+/- cell walls, Ara/Trp/Lac operons, Two-Component Systems (TCS) & Quorum Sensing, Inflammation, Cytokines/Chemokines, and Memory responses."),
                Map.of("title", "Section 3 & 5 & 6 Explicit Topics", "detail", "Added Bacterial Gene Mapping (Hfr/P1 cotransduction), Non-cell autonomous signalling, Plant Cell Fate Transition & Direct/Indirect Organogenesis, Recombination-based Cloning (Gateway/Gibson), Sanger/NGS, DNA-protein & PPI tools, Genomics & Proteomics.")
        ));
        sendText(exchange, 200, toJson(out), "application/json");
    }

    private static void handleGetFlashcards(HttpExchange exchange, Map<String, String> params) throws IOException {
        String secFilter = params.getOrDefault("section", "");
        List<Map<String, Object>> allQuestions = loadAllQuestions();
        List<Map<String, Object>> cards = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();

        for (Map<String, Object> q : allQuestions) {
            if ("REMOVED_ARCHIVED".equals(q.get("syllabusStatus"))) continue;
            if (!secFilter.isEmpty() && !secFilter.equalsIgnoreCase(String.valueOf(q.get("section")))) continue;
            String exp = String.valueOf(q.getOrDefault("explanation", "")).trim();
            if (exp.length() < 20) continue;
            String key = String.valueOf(q.getOrDefault("syllabusTopicId", "")) + "::" + String.valueOf(q.getOrDefault("questionCode", ""));
            if (!seenKeys.add(key)) continue;

            List<String> formulas = new ArrayList<>();
            if (q.get("formulas") instanceof List) {
                for (Object f : (List<?>) q.get("formulas")) formulas.add(String.valueOf(f));
            }
            cards.add(Map.of(
                    "id", q.get("id"),
                    "questionCode", String.valueOf(q.getOrDefault("questionCode", "")),
                    "syllabusTopicId", String.valueOf(q.getOrDefault("syllabusTopicId", "")),
                    "section", String.valueOf(q.getOrDefault("section", "")),
                    "subject", String.valueOf(q.getOrDefault("subject", "")),
                    "topic", String.valueOf(q.getOrDefault("topic", "")),
                    "syllabusStatus", String.valueOf(q.getOrDefault("syllabusStatus", "RETAINED")),
                    "front", String.valueOf(q.get("question")),
                    "back", exp,
                    "formulas", formulas
            ));
            if (cards.size() >= 80) break;
        }
        sendText(exchange, 200, toJson(cards), "application/json");
    }

    private static void handleAiExplain(HttpExchange exchange) throws IOException {
        Map<String, Object> req = parseObject(readBody(exchange.getRequestBody()));
        long qId = asLong(req.get("questionId"));
        String userAns = String.valueOf(req.getOrDefault("userResponse", "Not Attempted"));
        Map<Long, Map<String, Object>> qById = indexById(loadAllQuestions());
        Map<String, Object> q = qById.get(qId);
        if (q == null) {
            sendText(exchange, 404, "{\"error\":\"Question not found\"}", "application/json");
            return;
        }

        String prompt = "You are an expert GATE Biotechnology coach. Briefly explain step-by-step why the official answer is correct and clarify any trap in the candidate's response.\n"
                + "Question: " + q.get("question") + "\n"
                + "Options: " + q.get("options") + "\n"
                + "Candidate Answer: " + userAns + "\n"
                + "Official Answer: " + q.get("answer") + "\n"
                + "Reference Formulas: " + q.get("formulas");

        // Try local Ollama (qwen3:4b) if running, else fall back cleanly to deterministic curator explanation
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
            String payload = toJson(Map.of("model", "qwen3:4b", "prompt", prompt, "stream", false));
            HttpRequest httpReq = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:11434/api/generate"))
                    .timeout(Duration.ofSeconds(12))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            HttpResponse<String> resp = client.send(httpReq, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                Map<String, Object> o = parseObject(resp.body());
                String txt = String.valueOf(o.getOrDefault("response", "")).trim();
                if (!txt.isEmpty()) {
                    sendText(exchange, 200, toJson(Map.of("source", "ollama:qwen3:4b", "explanation", txt)), "application/json");
                    return;
                }
            }
        } catch (Exception ignored) {
            // Ollama not running locally -> deterministic curated coach breakdown
        }

        StringBuilder fb = new StringBuilder();
        fb.append("Concept Focus: ").append(q.getOrDefault("concepts", List.of())).append(". ");
        fb.append(q.getOrDefault("explanation", "Review the syllabus topic formulas carefully."));
        if (q.get("formulas") instanceof List && !((List<?>) q.get("formulas")).isEmpty()) {
            fb.append(" Key Formulas: ").append(q.get("formulas")).append(".");
        }
        sendText(exchange, 200, toJson(Map.of("source", "offline-coach", "explanation", fb.toString())), "application/json");
    }

    private static void handleReportQuestion(HttpExchange exchange) throws IOException {
        Map<String, Object> req = parseObject(readBody(exchange.getRequestBody()));
        Path issueFile = REPORTS_DIR.resolve("question-issues.json");
        List<Map<String, Object>> issues = new ArrayList<>();
        if (Files.exists(issueFile)) {
            Object parsed = new JsonParser(Files.readString(issueFile, StandardCharsets.UTF_8)).parseValue();
            if (parsed instanceof List) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> cast = (List<Map<String, Object>>) parsed;
                issues.addAll(cast);
            }
        }
        Map<String, Object> rec = new LinkedHashMap<>(req);
        rec.put("reportedAt", LocalDateTime.now().toString());
        issues.add(rec);
        Files.writeString(issueFile, toJson(issues), StandardCharsets.UTF_8);
        sendText(exchange, 200, toJson(Map.of("status", "RECORDED", "totalIssues", issues.size())), "application/json");
    }

    private static void handleSaveDraft(HttpExchange exchange) throws IOException {
        Map<String, Object> draft = parseObject(readBody(exchange.getRequestBody()));
        String attemptId = String.valueOf(draft.getOrDefault("attemptId", "active-draft")).replaceAll("[^a-zA-Z0-9._-]", "_");
        draft.put("savedAt", LocalDateTime.now().toString());
        String json = toJson(draft);
        Files.writeString(DRAFTS_DIR.resolve(attemptId + ".json"), json, StandardCharsets.UTF_8);
        Files.writeString(DRAFTS_DIR.resolve("active.json"), json, StandardCharsets.UTF_8);
        sendText(exchange, 200, "{\"status\":\"SAVED\"}", "application/json");
    }

    private static void handleGetLatestDraft(HttpExchange exchange) throws IOException {
        Path f = DRAFTS_DIR.resolve("active.json");
        if (!Files.exists(f)) {
            sendText(exchange, 200, "{}", "application/json");
            return;
        }
        sendText(exchange, 200, Files.readString(f, StandardCharsets.UTF_8), "application/json");
    }

    private static void handleGetDraft(HttpExchange exchange, String rawId) throws IOException {
        String id = rawId.replaceAll("[^a-zA-Z0-9._-]", "_");
        Path f = DRAFTS_DIR.resolve(id + ".json");
        if (!Files.exists(f)) {
            sendText(exchange, 404, "{\"error\":\"No draft\"}", "application/json");
            return;
        }
        sendText(exchange, 200, Files.readString(f, StandardCharsets.UTF_8), "application/json");
    }

    private static boolean matchesBucket(Map<String, Object> q, String bucket) {
        if ("Biotechnology".equalsIgnoreCase(bucket) || "BT".equalsIgnoreCase(bucket)) {
            return !"General Aptitude".equalsIgnoreCase(String.valueOf(q.get("section")));
        }
        return bucket.equalsIgnoreCase(String.valueOf(q.get("subject")))
                || bucket.equalsIgnoreCase(String.valueOf(q.get("section")))
                || bucket.equalsIgnoreCase(String.valueOf(q.get("syllabusTopicId")));
    }

    private static String topicProgressKey(Map<String, Object> q) {
        Object stid = q.get("syllabusTopicId");
        if (stid != null && !String.valueOf(stid).isBlank() && !"null".equals(String.valueOf(stid))) {
            return String.valueOf(stid);
        }
        return q.getOrDefault("subject", "General") + "::" + q.getOrDefault("topic", "General");
    }

    private static List<Map<String, Object>> loadAllQuestions() throws IOException {
        List<Map<String, Object>> all = new ArrayList<>();
        if (!Files.exists(QUESTIONS_DIR)) return all;
        List<Path> files = Files.walk(QUESTIONS_DIR)
                .filter(Files::isRegularFile)
                .filter(p -> p.toString().endsWith(".json"))
                .sorted()
                .collect(Collectors.toList());
        for (Path p : files) {
            String raw = Files.readString(p, StandardCharsets.UTF_8);
            Object parsed = new JsonParser(raw).parseValue();
            if (parsed instanceof List) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> list = (List<Map<String, Object>>) parsed;
                String rel = p.toString().replace('\\', '/');
                for (Map<String, Object> rawQ : list) {
                    Map<String, Object> q = new LinkedHashMap<>(rawQ);
                    if (!q.containsKey("type") && q.containsKey("questionType")) {
                        q.put("type", q.get("questionType"));
                    } else if (!q.containsKey("type")) {
                        q.put("type", "MCQ");
                    }
                    if (!q.containsKey("syllabusTopicId") && rel.contains("restriction-enzymes")) {
                        q.put("syllabusTopicId", "BT-S6-RD-01-01");
                        q.put("section", "Recombinant DNA Technology and Other Tools in Biotechnology");
                        q.put("syllabusStatus", "RETAINED");
                    }
                    all.add(q);
                }
            }
        }
        return all;
    }

    private static Map<Long, Map<String, Object>> indexById(List<Map<String, Object>> qs) {
        Map<Long, Map<String, Object>> map = new HashMap<>();
        synchronized (GENERATED_QUESTION_CACHE) {
            map.putAll(GENERATED_QUESTION_CACHE);
        }
        for (Map<String, Object> q : qs) {
            long id = asLong(q.get("id"));
            if (id > 0) map.put(id, q);
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Map<String, Object>> loadTopicProgress() throws IOException {
        Path f = PROGRESS_DIR.resolve("topicProgress.json");
        Map<String, Map<String, Object>> res = new LinkedHashMap<>();
        if (!Files.exists(f)) return res;
        Object val = new JsonParser(Files.readString(f, StandardCharsets.UTF_8)).parseValue();
        if (val instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) val).entrySet()) {
                if (e.getValue() instanceof Map) {
                    res.put(String.valueOf(e.getKey()), new LinkedHashMap<>((Map<String, Object>) e.getValue()));
                }
            }
        } else if (val instanceof List) {
            for (Object o : (List<?>) val) {
                if (o instanceof Map) {
                    Map<String, Object> m = new LinkedHashMap<>((Map<String, Object>) o);
                    String key = m.containsKey("syllabusTopicId") && !String.valueOf(m.get("syllabusTopicId")).isEmpty()
                            ? String.valueOf(m.get("syllabusTopicId"))
                            : m.getOrDefault("subject", "General") + "::" + m.getOrDefault("topic", "General");
                    res.put(key, m);
                }
            }
        }
        return res;
    }

    private static void saveTopicProgress(Map<String, Map<String, Object>> map) throws IOException {
        Files.writeString(PROGRESS_DIR.resolve("topicProgress.json"), toJson(map), StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    private static Map<Long, Map<String, Object>> loadQuestionProgress() throws IOException {
        Path f = PROGRESS_DIR.resolve("questionProgress.json");
        Map<Long, Map<String, Object>> res = new LinkedHashMap<>();
        if (!Files.exists(f)) return res;
        Object val = new JsonParser(Files.readString(f, StandardCharsets.UTF_8)).parseValue();
        if (val instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) val).entrySet()) {
                try {
                    long k = Long.parseLong(String.valueOf(e.getKey()));
                    if (e.getValue() instanceof Map) res.put(k, new LinkedHashMap<>((Map<String, Object>) e.getValue()));
                } catch (Exception ignored) {}
            }
        }
        return res;
    }

    private static void saveQuestionProgress(Map<Long, Map<String, Object>> map) throws IOException {
        Map<String, Object> strKeyed = new LinkedHashMap<>();
        map.forEach((k, v) -> strKeyed.put(String.valueOf(k), v));
        Files.writeString(PROGRESS_DIR.resolve("questionProgress.json"), toJson(strKeyed), StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    private static Map<Long, Map<String, Object>> loadMistakes() throws IOException {
        Path f = PROGRESS_DIR.resolve("mistakes.json");
        Map<Long, Map<String, Object>> res = new LinkedHashMap<>();
        if (!Files.exists(f)) return res;
        Object val = new JsonParser(Files.readString(f, StandardCharsets.UTF_8)).parseValue();
        if (val instanceof List) {
            for (Object o : (List<?>) val) {
                if (o instanceof Map) {
                    Map<String, Object> m = new LinkedHashMap<>((Map<String, Object>) o);
                    res.put(asLong(m.get("questionId")), m);
                }
            }
        } else if (val instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) val).entrySet()) {
                if (e.getValue() instanceof Map) {
                    Map<String, Object> m = new LinkedHashMap<>((Map<String, Object>) e.getValue());
                    res.put(asLong(m.get("questionId")), m);
                }
            }
        }
        return res;
    }

    private static void saveMistakes(Map<Long, Map<String, Object>> map) throws IOException {
        Files.writeString(PROGRESS_DIR.resolve("mistakes.json"), toJson(new ArrayList<>(map.values())), StandardCharsets.UTF_8);
    }

    private static boolean isAttempted(Object resp) {
        if (resp == null) return false;
        if (resp instanceof List) return !((List<?>) resp).isEmpty();
        return !String.valueOf(resp).trim().isEmpty();
    }

    private static boolean evalListAnswer(Object expectedObj, Object userObj) {
        Set<Integer> exp = toIntSet(expectedObj);
        Set<Integer> usr = toIntSet(userObj);
        return !exp.isEmpty() && exp.equals(usr);
    }

    private static Set<Integer> toIntSet(Object obj) {
        Set<Integer> set = new HashSet<>();
        if (obj instanceof List) {
            for (Object o : (List<?>) obj) {
                if (o instanceof Number) set.add(((Number) o).intValue());
                else {
                    try { set.add(Integer.parseInt(String.valueOf(o).trim())); } catch (Exception ignored) {}
                }
            }
        } else if (obj instanceof Number) {
            set.add(((Number) obj).intValue());
        }
        return set;
    }

    private static boolean evalNatAnswer(Map<String, Object> q, Object userObj) {
        try {
            double usr = Double.parseDouble(String.valueOf(userObj).trim());
            Object rangeObj = q.get("acceptedRange");
            if (rangeObj instanceof List && ((List<?>) rangeObj).size() == 2) {
                double lo = ((Number) ((List<?>) rangeObj).get(0)).doubleValue();
                double hi = ((Number) ((List<?>) rangeObj).get(1)).doubleValue();
                return usr >= (lo - 1e-6) && usr <= (hi + 1e-6);
            }
            double exp = Double.parseDouble(String.valueOf(q.get("answer")).trim());
            double tol = q.get("tolerance") instanceof Number ? ((Number) q.get("tolerance")).doubleValue() : 0.01;
            return Math.abs(exp - usr) <= Math.max(tol, 1e-6);
        } catch (Exception e) {
            return false;
        }
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> map = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) return map;
        for (String pair : rawQuery.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                String k = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
                map.put(k, v);
            }
        }
        return map;
    }

    private static int extractQNum(String qNum) {
        try {
            String digits = qNum.replaceAll("[^0-9]", "");
            return digits.isEmpty() ? 999 : Integer.parseInt(digits);
        } catch (Exception e) {
            return 999;
        }
    }

    private static int parseInt(String s, int defVal) {
        try { return s == null || s.isEmpty() ? defVal : Integer.parseInt(s.trim()); }
        catch (Exception e) { return defVal; }
    }

    private static int asInt(Object o) {
        return o instanceof Number ? ((Number) o).intValue() : 0;
    }

    private static long asLong(Object o) {
        return o instanceof Number ? ((Number) o).longValue() : 0L;
    }

    private static double round1(double v) { return Math.round(v * 10.0) / 10.0; }
    private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }

    private static String readBody(InputStream is) throws IOException {
        return new String(is.readAllBytes(), StandardCharsets.UTF_8);
    }

    private static void sendText(HttpExchange exchange, int status, String body, String contentType) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType + "; charset=utf-8");
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String getContentType(String path) {
        if (path.endsWith(".html")) return "text/html; charset=utf-8";
        if (path.endsWith(".css")) return "text/css; charset=utf-8";
        if (path.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (path.endsWith(".json")) return "application/json; charset=utf-8";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".jpg")) return "image/jpeg";
        return "application/octet-stream";
    }

    // ==================== AI PREDICTION & GATE BT 2027 FORECAST ENGINE ====================

    private static final Map<Long, Map<String, Object>> GENERATED_QUESTION_CACHE =
            Collections.synchronizedMap(new LinkedHashMap<>());
    private static final java.util.concurrent.atomic.AtomicLong GENERATED_ID_SEQ =
            new java.util.concurrent.atomic.AtomicLong(990000L);

    private static final Set<String> ARCHETYPE_TOPIC_IDS = Set.of(
            "BT-S1-CA-01-04", "BT-S1-PS-01-04", "BT-S1-LA-01-03",
            "BT-S1-DE-01-01", "BT-S1-NM-01-02", "BT-S1-PS-01-02",
            "BT-S2-BC-02-03", "BT-S2-BC-03-02", "BT-S4-BE-01-01",
            "BT-S4-BE-01-02", "BT-S4-BE-01-03", "BT-S4-UD-01-01",
            "BT-S4-UD-01-02", "BT-S4-PC-01-01", "BT-S4-PC-01-02",
            "BT-S3-GE-01-04", "BT-S2-MB-02-03", "BT-S5-PB-01-01",
            "BT-S3-CB-01-02"
    );

    private static void handleGetPredictions(HttpExchange exchange) throws IOException {
        List<Map<String, Object>> allQuestions = loadAllQuestions();
        Map<String, Map<String, Object>> topicProgress = loadTopicProgress();
        Map<Long, Map<String, Object>> mistakes = loadMistakes();
        Map<String, Object> data = computePredictionsData(allQuestions, topicProgress, mistakes);
        sendText(exchange, 200, toJson(data), "application/json");
    }

    private static void handleAiPredictQuestion(HttpExchange exchange) throws IOException {
        Map<String, Object> req = parseObject(readBody(exchange.getRequestBody()));
        String requestedTopicId = req.get("topicId") != null ? String.valueOf(req.get("topicId")).trim() : "auto";
        boolean useOllama = Boolean.TRUE.equals(req.get("useOllama"))
                || "true".equalsIgnoreCase(String.valueOf(req.get("useOllama")));

        List<Map<String, Object>> allQuestions = loadAllQuestions();
        Map<String, Map<String, Object>> topicProgress = loadTopicProgress();
        Map<Long, Map<String, Object>> mistakes = loadMistakes();
        List<Map<String, Object>> activeTopics = loadActiveSyllabusTopics();
        Map<String, Object> pred = computePredictionsData(allQuestions, topicProgress, mistakes);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> forecasts = (List<Map<String, Object>>) pred.get("topicForecasts");
        Map<String, Map<String, Object>> forecastById = new LinkedHashMap<>();
        for (Map<String, Object> f : forecasts) {
            forecastById.put(String.valueOf(f.get("syllabusTopicId")), f);
        }

        Map<String, Object> generated = generatePredictiveQuestion(
                requestedTopicId, useOllama, allQuestions, activeTopics, forecasts, forecastById);
        sendText(exchange, 200, toJson(generated), "application/json");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> loadActiveSyllabusTopics() throws IOException {
        List<Map<String, Object>> list = new ArrayList<>();
        Path file = SYLLABUS_DIR.resolve("gate-bt-2027.json");
        if (!Files.exists(file)) return list;
        Map<String, Object> syl = parseObject(Files.readString(file, StandardCharsets.UTF_8));
        List<Map<String, Object>> sections = (List<Map<String, Object>>) syl.get("sections");
        if (sections == null) return list;
        for (Map<String, Object> sec : sections) {
            String secName = String.valueOf(sec.getOrDefault("name", ""));
            String secCode = String.valueOf(sec.getOrDefault("code", ""));
            List<Map<String, Object>> subjects = (List<Map<String, Object>>) sec.get("subjects");
            if (subjects == null) continue;
            for (Map<String, Object> subj : subjects) {
                String subjName = String.valueOf(subj.getOrDefault("name", ""));
                List<Map<String, Object>> chapters = (List<Map<String, Object>>) subj.get("chapters");
                if (chapters == null) continue;
                for (Map<String, Object> chap : chapters) {
                    String chapName = String.valueOf(chap.getOrDefault("name", ""));
                    List<Map<String, Object>> topics = (List<Map<String, Object>>) chap.get("topics");
                    if (topics == null) continue;
                    for (Map<String, Object> top : topics) {
                        String status = String.valueOf(top.getOrDefault("status", "RETAINED"));
                        if ("REMOVED_ARCHIVED".equals(status)) continue;
                        Map<String, Object> meta = new LinkedHashMap<>();
                        meta.put("syllabusTopicId", String.valueOf(top.get("id")));
                        meta.put("name", String.valueOf(top.getOrDefault("name", "")));
                        meta.put("section", secName);
                        meta.put("sectionCode", secCode);
                        meta.put("subject", subjName);
                        meta.put("chapter", chapName);
                        meta.put("status", status);
                        meta.put("subtopics", top.getOrDefault("subtopics", List.of()));
                        list.add(meta);
                    }
                }
            }
        }
        return list;
    }

    private static Map<String, Object> computePredictionsData(
            List<Map<String, Object>> allQuestions,
            Map<String, Map<String, Object>> topicProgress,
            Map<Long, Map<String, Object>> mistakes) throws IOException {

        List<Map<String, Object>> activeTopics = loadActiveSyllabusTopics();
        List<Map<String, Object>> pyqs = allQuestions.stream()
                .filter(q -> "OFFICIAL_PYQ".equals(q.get("questionOrigin")))
                .collect(Collectors.toList());

        Map<String, List<Map<String, Object>>> pyqByTopic = pyqs.stream()
                .collect(Collectors.groupingBy(BioQuestServer::topicProgressKey));

        // Year-by-year format shift (2010..2026)
        Map<Integer, int[]> yrCounts = new TreeMap<>(); // [total, mcq, msq, nat]
        for (int y = 2010; y <= 2026; y++) yrCounts.put(y, new int[4]);
        for (Map<String, Object> q : pyqs) {
            int y = asInt(q.get("year"));
            if (y < 2010 || y > 2026) continue;
            int[] arr = yrCounts.get(y);
            arr[0]++;
            String tp = String.valueOf(q.getOrDefault("type", "MCQ")).toUpperCase();
            if ("MSQ".equals(tp)) arr[2]++;
            else if ("NAT".equals(tp)) arr[3]++;
            else arr[1]++;
        }
        List<Map<String, Object>> yearFormatTrend = new ArrayList<>();
        int recentTot = 0, recentNat = 0, recentMsq = 0;
        for (Map.Entry<Integer, int[]> e : yrCounts.entrySet()) {
            int y = e.getKey();
            int[] arr = e.getValue();
            int tot = Math.max(1, arr[0]);
            if (y >= 2021) {
                recentTot += arr[0];
                recentNat += arr[3];
                recentMsq += arr[2];
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("year", y);
            row.put("total", arr[0]);
            row.put("mcq", arr[1]);
            row.put("msq", arr[2]);
            row.put("nat", arr[3]);
            row.put("mcqPct", round1(arr[1] * 100.0 / tot));
            row.put("msqPct", round1(arr[2] * 100.0 / tot));
            row.put("natPct", round1(arr[3] * 100.0 / tot));
            yearFormatTrend.add(row);
        }

        // Count active/review mistakes per syllabusTopicId
        Map<String, Integer> activeMistakeCounts = new HashMap<>();
        for (Map<String, Object> m : mistakes.values()) {
            String st = String.valueOf(m.getOrDefault("status", ""));
            if ("ACTIVE".equals(st) || "REVIEW".equals(st)) {
                String tid = String.valueOf(m.getOrDefault("syllabusTopicId", ""));
                if (!tid.isBlank() && !"null".equals(tid)) {
                    activeMistakeCounts.merge(tid, 1, Integer::sum);
                }
            }
        }

        List<Map<String, Object>> forecasts = new ArrayList<>();
        Map<String, Double> sectionProbSum = new LinkedHashMap<>();
        int newlyAddedCount = 0;
        int expandedCount = 0;
        int highRiskCount = 0;

        for (Map<String, Object> meta : activeTopics) {
            String tid = String.valueOf(meta.get("syllabusTopicId"));
            String section = String.valueOf(meta.get("section"));
            String status = String.valueOf(meta.get("status"));
            if ("NEWLY_ADDED".equals(status)) newlyAddedCount++;
            else if ("EXPANDED".equals(status)) expandedCount++;

            List<Map<String, Object>> tPyqs = pyqByTopic.getOrDefault(tid, Collections.emptyList());
            int histCount = tPyqs.size();
            int histMarks = 0;
            int recentCount = 0;
            int lastSeenYear = 0;
            int mcqCount = 0, msqCount = 0, natCount = 0;
            for (Map<String, Object> q : tPyqs) {
                int y = asInt(q.get("year"));
                histMarks += Math.max(1, asInt(q.get("marks")));
                if (y >= 2021) recentCount++;
                if (y > lastSeenYear) lastSeenYear = y;
                String qt = String.valueOf(q.getOrDefault("type", "MCQ")).toUpperCase();
                if ("MSQ".equals(qt)) msqCount++;
                else if ("NAT".equals(qt)) natCount++;
                else mcqCount++;
            }

            double histWeight = Math.min(48.0, histCount * 1.9 + recentCount * 3.5 + histMarks * 0.40);
            double overdueBoost = 0.0;
            if (histCount >= 3 && lastSeenYear > 0 && lastSeenYear <= 2024) {
                overdueBoost = Math.min(18.0, (2026 - lastSeenYear) * 4.5);
            } else if ("NEWLY_ADDED".equals(status) && histCount == 0) {
                overdueBoost = 14.0;
            }
            double shiftBoost = "NEWLY_ADDED".equals(status) ? 30.0
                    : ("EXPANDED".equals(status) ? 16.0
                    : ("Engineering Mathematics".equals(section) ? 8.0 : 2.0));

            double rawProb = 24.0 + histWeight * 0.85 + overdueBoost + shiftBoost;
            double probScore = round1(Math.max(18.0, Math.min(99.0, rawProb)));

            Map<String, Object> tp = topicProgress.get(tid);
            int mastery = tp == null ? 0 : asInt(tp.get("mastery"));
            int mErr = activeMistakeCounts.getOrDefault(tid, 0);
            double air1Risk = round1(Math.min(99.0, probScore * (100.0 - mastery) / 100.0 + Math.min(12.0, mErr * 4.0)));
            if (air1Risk >= 55.0) highRiskCount++;

            String likelyFormat;
            if (natCount >= Math.max(2, (int) Math.ceil(mcqCount * 0.45))
                    || "Engineering Mathematics".equals(section)
                    || tid.startsWith("BT-S4-BE") || tid.startsWith("BT-S4-PC") || tid.equals("BT-S4-UD-01-01")) {
                likelyFormat = "NAT-Heavy";
            } else if ("NEWLY_ADDED".equals(status) || "EXPANDED".equals(status) || msqCount >= 2
                    || tid.startsWith("BT-S2-IM") || tid.startsWith("BT-S3-CB")) {
                likelyFormat = "MSQ-Prone";
            } else {
                likelyFormat = "Conceptual MCQ";
            }

            String tier = probScore >= 72.0 ? "MUST_MASTER" : (probScore >= 54.0 ? "HIGH_YIELD" : "WATCHLIST");
            StringBuilder why = new StringBuilder();
            if ("NEWLY_ADDED".equals(status)) {
                why.append("Newly added in IIT Madras 2027 syllabus");
            } else if ("EXPANDED".equals(status)) {
                why.append("Explicitly expanded for GATE 2027");
            } else if (histCount >= 12) {
                why.append("Perennial anchor (").append(histCount).append(" PYQs / ").append(histMarks).append("M)");
            } else {
                why.append("Historical core (").append(histCount).append(" PYQs)");
            }
            if (overdueBoost >= 8.0 && lastSeenYear > 0) {
                why.append(" + overdue since ").append(lastSeenYear);
            }
            if (mastery < 40) {
                why.append(" • Low current mastery (").append(mastery).append("%)");
            }
            if (mErr > 0) {
                why.append(" • ").append(mErr).append(" open mistake(s)");
            }

            Map<String, Object> f = new LinkedHashMap<>();
            f.put("syllabusTopicId", tid);
            f.put("topicName", meta.get("name"));
            f.put("section", section);
            f.put("sectionCode", meta.get("sectionCode"));
            f.put("subject", meta.get("subject"));
            f.put("syllabusStatus", status);
            f.put("subtopics", meta.get("subtopics"));
            f.put("historicalCount", histCount);
            f.put("historicalMarks", histMarks);
            f.put("recentCount", recentCount);
            f.put("lastSeenYear", lastSeenYear);
            f.put("mcqCount", mcqCount);
            f.put("msqCount", msqCount);
            f.put("natCount", natCount);
            f.put("likelyFormat", likelyFormat);
            f.put("probabilityScore", probScore);
            f.put("currentMastery", mastery);
            f.put("openMistakes", mErr);
            f.put("air1RiskScore", air1Risk);
            f.put("predictionTier", tier);
            f.put("hasVerifiedGenerator", ARCHETYPE_TOPIC_IDS.contains(tid));
            f.put("aiRationale", why.toString());
            forecasts.add(f);

            sectionProbSum.merge(section, probScore, Double::sum);
        }

        forecasts.sort((a, b) -> {
            int cmp = Double.compare(((Number) b.get("probabilityScore")).doubleValue(),
                    ((Number) a.get("probabilityScore")).doubleValue());
            if (cmp != 0) return cmp;
            return Double.compare(((Number) b.get("air1RiskScore")).doubleValue(),
                    ((Number) a.get("air1RiskScore")).doubleValue());
        });

        // Build diverse 7-Day AI AIR-1 Study Schedule from highest air1RiskScore topics
        List<Map<String, Object>> riskSorted = new ArrayList<>(forecasts);
        riskSorted.sort((a, b) -> Double.compare(((Number) b.get("air1RiskScore")).doubleValue(),
                ((Number) a.get("air1RiskScore")).doubleValue()));
        List<Map<String, Object>> chosenDays = new ArrayList<>();
        Set<String> pickedIds = new HashSet<>();
        Set<String> seenSections = new HashSet<>();
        for (Map<String, Object> f : riskSorted) {
            if (chosenDays.size() >= 7) break;
            String sec = String.valueOf(f.get("section"));
            if (!seenSections.contains(sec)) {
                seenSections.add(sec);
                pickedIds.add(String.valueOf(f.get("syllabusTopicId")));
                chosenDays.add(f);
            }
        }
        for (Map<String, Object> f : riskSorted) {
            if (chosenDays.size() >= 7) break;
            String tid = String.valueOf(f.get("syllabusTopicId"));
            if (!pickedIds.contains(tid)) {
                pickedIds.add(tid);
                chosenDays.add(f);
            }
        }
        List<Map<String, Object>> sevenDayPlan = new ArrayList<>();
        for (int i = 0; i < chosenDays.size(); i++) {
            Map<String, Object> f = chosenDays.get(i);
            String tid = String.valueOf(f.get("syllabusTopicId"));
            String fmt = String.valueOf(f.get("likelyFormat"));
            Map<String, Object> day = new LinkedHashMap<>();
            day.put("day", "Day " + (i + 1));
            day.put("syllabusTopicId", tid);
            day.put("topicName", f.get("topicName"));
            day.put("section", f.get("section"));
            day.put("syllabusStatus", f.get("syllabusStatus"));
            day.put("probabilityScore", f.get("probabilityScore"));
            day.put("air1RiskScore", f.get("air1RiskScore"));
            day.put("likelyFormat", fmt);
            day.put("targetQuestions", 15);
            day.put("focusAction", "Solve 15 " + fmt + " drills + generate 3 fresh AI variants + log traps");
            day.put("drillUrl", "exam.html?blueprint=custom&topicId=" + tid + "&count=15&topicName="
                    + java.net.URLEncoder.encode(String.valueOf(f.get("topicName")), StandardCharsets.UTF_8));
            sevenDayPlan.add(day);
        }

        // Cross-topic multi-concept integration pairs (high 2-mark incidence)
        List<Map<String, Object>> multiConceptPairs = buildMultiConceptPairs();

        String topSection = sectionProbSum.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse("Fundamentals of Biological Engineering");

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("methodologyNote", "Statistical forecasts synthesize 2007-2026 official GATE BT PYQ frequencies, cyclical topic gaps, IIT Madras 2027 curriculum changes, and your live BioQuest mastery/mistake profile. These are probability-guided preparation priorities, not official exam guarantees.");
        summary.put("totalPyqsAnalyzed", pyqs.size());
        summary.put("activeTopicsCount", forecasts.size());
        summary.put("newlyAddedCount", newlyAddedCount);
        summary.put("expandedCount", expandedCount);
        summary.put("highRiskTopicsCount", highRiskCount);
        summary.put("topPredictedSection", topSection);
        summary.put("natShare2021to2026Pct", recentTot > 0 ? round1(recentNat * 100.0 / recentTot) : 0.0);
        summary.put("msqShare2021to2026Pct", recentTot > 0 ? round1(recentMsq * 100.0 / recentTot) : 0.0);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("summary", summary);
        res.put("yearFormatTrend", yearFormatTrend);
        res.put("topicForecasts", forecasts);
        res.put("sevenDayPlan", sevenDayPlan);
        res.put("multiConceptPairs", multiConceptPairs);
        return res;
    }

    private static List<Map<String, Object>> buildMultiConceptPairs() {
        List<Map<String, Object>> pairs = new ArrayList<>();
        pairs.add(makePair("BT-S4-BE-01-01", "Enzyme Kinetics & Inhibition", "BT-S4-BE-01-02", "CSTR / PFR / Thiele Modulus",
                "Immobilized enzyme Michaelis-Menten rate plugged into CSTR design or internal diffusion effectiveness factor", "2M NAT"));
        pairs.add(makePair("BT-S1-CA-01-04", "Gradient, Divergence & Curl", "BT-S4-BE-01-02", "Transport & Diffusion in Pellets",
                "3D concentration gradient / flux divergence mapped directly to bioreactor mass flux (2027 IITM Engineering Math emphasis)", "2M NAT"));
        pairs.add(makePair("BT-S1-PS-01-04", "Bayesian Statistics", "BT-S2-IM-01-03", "Diagnostics / Monoclonal ELISA",
                "Computing true post-test positive predictive value (PPV) from assay sensitivity, specificity, and prevalence", "2M NAT"));
        pairs.add(makePair("BT-S2-MB-02-03", "Two-Component Systems & QS", "BT-S2-MB-02-02", "Bacterial Operons (Lac/Trp/Ara)",
                "Histidine-kinase auto-phosphorylation cascade driving quorum-sensing promoter activation (NEW + EXPANDED 2027)", "2M MSQ"));
        pairs.add(makePair("BT-S3-GE-01-04", "Hardy-Weinberg Equilibrium", "BT-S3-GE-01-01", "Linkage & Recombination Mapping",
                "Tracking linked allele frequencies and heterozygote carrier prevalence across generations", "2M NAT"));
        pairs.add(makePair("BT-S4-PC-01-01", "2nd-Order Process Dynamics", "BT-S4-BE-01-03", "Chemostat / Fed-Batch Control",
                "Percent overshoot, damping factor, and PID response tuning on dissolved oxygen or pH control loops", "2M NAT"));
        return pairs;
    }

    private static Map<String, Object> makePair(String idA, String nameA, String idB, String nameB, String angle, String format) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("topicIdA", idA);
        m.put("topicA", nameA);
        m.put("topicIdB", idB);
        m.put("topicB", nameB);
        m.put("integrationPattern", angle);
        m.put("expectedFormat", format);
        return m;
    }

    /**
     * AI-Predicted GATE BT 2027 Mock Builder:
     * Exact official distribution: 10 GA (15M) + 9 Engg Math (13M) + 46 Core BT (72M) = 65 Qs, 100M.
     * Weighted by topic predicted 2027 probability + student AIR-1 Risk gap + NAT/MSQ trend alignment.
     */
    private static List<Map<String, Object>> buildAiPredicted2027Mock(
            List<Map<String, Object>> allQuestions,
            Map<String, Map<String, Object>> topicProgress,
            Map<Long, Map<String, Object>> qProgress) throws IOException {

        Map<String, Object> pred = computePredictionsData(allQuestions, topicProgress, Collections.emptyMap());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> forecasts = (List<Map<String, Object>>) pred.get("topicForecasts");
        Map<String, Double> riskByTopic = new HashMap<>();
        for (Map<String, Object> f : forecasts) {
            double prob = ((Number) f.get("probabilityScore")).doubleValue();
            double risk = ((Number) f.get("air1RiskScore")).doubleValue();
            riskByTopic.put(String.valueOf(f.get("syllabusTopicId")), prob * 0.65 + risk * 0.55);
        }

        List<Map<String, Object>> active = allQuestions.stream()
                .filter(q -> !"REMOVED_ARCHIVED".equals(q.get("syllabusStatus")))
                .collect(Collectors.toList());

        List<Map<String, Object>> gaPool = active.stream()
                .filter(q -> "General Aptitude".equalsIgnoreCase(String.valueOf(q.get("section"))))
                .collect(Collectors.toList());
        List<Map<String, Object>> mathPool = active.stream()
                .filter(q -> "Engineering Mathematics".equalsIgnoreCase(String.valueOf(q.get("section"))))
                .collect(Collectors.toList());
        List<Map<String, Object>> corePool = active.stream()
                .filter(q -> !"General Aptitude".equalsIgnoreCase(String.valueOf(q.get("section")))
                        && !"Engineering Mathematics".equalsIgnoreCase(String.valueOf(q.get("section"))))
                .collect(Collectors.toList());

        Set<Long> used = new HashSet<>();
        Map<String, Integer> topicCap = new HashMap<>();
        List<Map<String, Object>> gaList = new ArrayList<>();
        List<Map<String, Object>> mathList = new ArrayList<>();
        List<Map<String, Object>> coreList = new ArrayList<>();

        pickPredictedBucket(gaPool, 1, 5, riskByTopic, qProgress, used, topicCap, gaList);
        pickPredictedBucket(gaPool, 2, 5, riskByTopic, qProgress, used, topicCap, gaList);

        pickPredictedBucket(mathPool, 1, 5, riskByTopic, qProgress, used, topicCap, mathList);
        pickPredictedBucket(mathPool, 2, 4, riskByTopic, qProgress, used, topicCap, mathList);

        pickPredictedBucket(corePool, 1, 20, riskByTopic, qProgress, used, topicCap, coreList);
        pickPredictedBucket(corePool, 2, 26, riskByTopic, qProgress, used, topicCap, coreList);

        List<Map<String, Object>> result = new ArrayList<>(gaList);
        List<Map<String, Object>> techList = new ArrayList<>();
        techList.addAll(mathList);
        techList.addAll(coreList);
        techList.sort(Comparator.comparingInt(q -> asInt(q.get("marks"))));
        result.addAll(techList);

        while (result.size() < 65) {
            Optional<Map<String, Object>> extra = corePool.stream()
                    .filter(q -> !used.contains(asLong(q.get("id"))))
                    .findFirst();
            if (extra.isEmpty()) break;
            used.add(asLong(extra.get().get("id")));
            result.add(extra.get());
        }
        return result;
    }

    private static void pickPredictedBucket(
            List<Map<String, Object>> pool,
            int marks,
            int targetCount,
            Map<String, Double> riskByTopic,
            Map<Long, Map<String, Object>> qProgress,
            Set<Long> used,
            Map<String, Integer> topicCap,
            List<Map<String, Object>> out) {

        Random rnd = java.util.concurrent.ThreadLocalRandom.current();
        List<Map<String, Object>> candidates = pool.stream()
                .filter(q -> asInt(q.get("marks")) == marks)
                .filter(q -> !used.contains(asLong(q.get("id"))))
                .collect(Collectors.toList());

        Map<Long, Double> scores = new HashMap<>();
        for (Map<String, Object> q : candidates) {
            long id = asLong(q.get("id"));
            String tid = topicProgressKey(q);
            double s = riskByTopic.getOrDefault(tid, 45.0);
            String type = String.valueOf(q.getOrDefault("type", "MCQ")).toUpperCase();
            if ("NAT".equals(type) || "MSQ".equals(type)) s += 9.0;
            if (!qProgress.containsKey(id)) s += 14.0;
            s += rnd.nextDouble() * 7.5;
            scores.put(id, s);
        }
        candidates.sort((a, b) -> Double.compare(
                scores.getOrDefault(asLong(b.get("id")), 0.0),
                scores.getOrDefault(asLong(a.get("id")), 0.0)));

        // Pass 1: diversity cap of max 3 per topic across the paper
        for (Map<String, Object> q : candidates) {
            if (out.size() >= targetCount && marks == 1) break; // per-call cap below
            long id = asLong(q.get("id"));
            String tid = topicProgressKey(q);
            if (topicCap.getOrDefault(tid, 0) < 3) {
                used.add(id);
                topicCap.merge(tid, 1, Integer::sum);
                out.add(q);
                if (countWithMarks(out, marks) >= targetCount) return;
            }
        }
        // Pass 2: relax cap if bucket still short
        for (Map<String, Object> q : candidates) {
            if (countWithMarks(out, marks) >= targetCount) return;
            long id = asLong(q.get("id"));
            if (!used.contains(id)) {
                used.add(id);
                out.add(q);
            }
        }
    }

    private static int countWithMarks(List<Map<String, Object>> list, int marks) {
        int c = 0;
        for (Map<String, Object> q : list) {
            if (asInt(q.get("marks")) == marks) c++;
        }
        return c;
    }

    private static Map<String, Object> generatePredictiveQuestion(
            String requestedTopicId,
            boolean useOllama,
            List<Map<String, Object>> allQuestions,
            List<Map<String, Object>> activeTopics,
            List<Map<String, Object>> forecasts,
            Map<String, Map<String, Object>> forecastById) {

        Random rnd = java.util.concurrent.ThreadLocalRandom.current();
        String chosenTid = requestedTopicId;
        if (chosenTid == null || chosenTid.isBlank() || "auto".equalsIgnoreCase(chosenTid)) {
            List<Map<String, Object>> topRisk = new ArrayList<>(forecasts);
            topRisk.sort((a, b) -> Double.compare(
                    ((Number) b.get("air1RiskScore")).doubleValue(),
                    ((Number) a.get("air1RiskScore")).doubleValue()));
            List<Map<String, Object>> pool = new ArrayList<>();
            for (Map<String, Object> f : topRisk) {
                if (Boolean.TRUE.equals(f.get("hasVerifiedGenerator"))) pool.add(f);
            }
            if (pool.isEmpty()) pool = topRisk;
            int lim = Math.min(6, pool.size());
            chosenTid = lim > 0 ? String.valueOf(pool.get(rnd.nextInt(lim)).get("syllabusTopicId")) : "BT-S1-CA-01-04";
        }

        Map<String, Object> forecast = forecastById.get(chosenTid);
        Map<String, Object> topicMeta = null;
        for (Map<String, Object> t : activeTopics) {
            if (chosenTid.equals(t.get("syllabusTopicId"))) {
                topicMeta = t;
                break;
            }
        }
        if (topicMeta == null && !activeTopics.isEmpty()) {
            topicMeta = activeTopics.get(0);
            chosenTid = String.valueOf(topicMeta.get("syllabusTopicId"));
            forecast = forecastById.get(chosenTid);
        }

        String rationale = forecast != null
                ? "2027 Probability " + forecast.get("probabilityScore") + "/100 • AIR-1 Risk "
                  + forecast.get("air1RiskScore") + " • " + forecast.get("likelyFormat")
                  + " (" + forecast.get("aiRationale") + ")"
                : "GATE BT 2027 Predictive Target";

        // Optional local Ollama synthesis when requested by user
        if (useOllama && topicMeta != null) {
            Map<String, Object> aiQ = tryOllamaGenerateQuestion(chosenTid, topicMeta, forecast, allQuestions, rationale);
            if (aiQ != null) return aiQ;
        }

        Map<String, Object> q;
        switch (chosenTid) {
            case "BT-S1-CA-01-04": q = genVectorCalculusNat(rnd); break;
            case "BT-S1-PS-01-04": q = genBayesianNat(rnd); break;
            case "BT-S1-LA-01-03": q = genEigenvalueNat(rnd); break;
            case "BT-S1-DE-01-01": q = genFirstOrderOdeNat(rnd); break;
            case "BT-S1-NM-01-02": q = genSimpsonIntegrationNat(rnd); break;
            case "BT-S1-PS-01-02": q = genPoissonNat(rnd); break;
            case "BT-S2-BC-02-03": q = genBioenergeticsDgNat(rnd); break;
            case "BT-S2-BC-03-02":
            case "BT-S4-BE-01-01": q = genEnzymeInhibitionNat(rnd, chosenTid); break;
            case "BT-S4-BE-01-02": q = genThieleCstrNat(rnd); break;
            case "BT-S4-BE-01-03": q = rnd.nextBoolean() ? genChemostatNat(rnd) : genDoublingTimeNat(rnd); break;
            case "BT-S4-UD-01-01": q = genSterilizationNat(rnd); break;
            case "BT-S4-UD-01-02": q = genCentrifugeRcfNat(rnd); break;
            case "BT-S4-PC-01-01":
            case "BT-S4-PC-01-02": q = genPidOvershootNat(rnd, chosenTid); break;
            case "BT-S3-GE-01-04": q = genHardyWeinbergNat(rnd); break;
            case "BT-S2-MB-02-03":
            case "BT-S5-PB-01-01":
            case "BT-S3-CB-01-02": q = genDeep2027Msq(rnd, chosenTid); break;
            default: q = genSynthesizedTopicVariant(rnd, chosenTid, topicMeta, allQuestions); break;
        }

        if (topicMeta != null) {
            q.putIfAbsent("syllabusTopicId", chosenTid);
            q.putIfAbsent("topicName", topicMeta.get("name"));
            q.putIfAbsent("section", topicMeta.get("section"));
            q.putIfAbsent("subject", topicMeta.get("subject"));
            q.putIfAbsent("syllabusStatus", topicMeta.get("status"));
        }
        q.put("questionId", "AIPRED-" + Math.abs(rnd.nextInt(900000) + 100000));
        q.put("predictionRationale", rationale);
        return q;
    }

    private static Map<String, Object> tryOllamaGenerateQuestion(
            String tid, Map<String, Object> meta, Map<String, Object> forecast,
            List<Map<String, Object>> allQuestions, String rationale) {
        try {
            List<String> sampleStems = allQuestions.stream()
                    .filter(x -> tid.equals(x.get("syllabusTopicId")))
                    .limit(2)
                    .map(x -> String.valueOf(x.get("question")))
                    .collect(Collectors.toList());
            String prompt = "Create ONE hard original GATE Biotechnology 2027 2-mark question in strict JSON (no markdown).\n"
                    + "Topic: " + meta.get("name") + " (" + meta.get("section") + ")\n"
                    + "Subtopics: " + meta.get("subtopics") + "\n"
                    + "Expected style: " + (forecast != null ? forecast.get("likelyFormat") : "MSQ/NAT") + "\n"
                    + (sampleStems.isEmpty() ? "" : "Reference PYQ flavor: " + sampleStems + "\n")
                    + "Return ONLY JSON with keys: type (MCQ|MSQ|NAT), marks (2), question, options (array of 4 strings, or [] for NAT), "
                    + "answer (int index for MCQ, array of ints for MSQ, number for NAT), explanation, trapAlert, formulas (array of strings).";

            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
            String payload = toJson(Map.of("model", "qwen3:4b", "prompt", prompt, "stream", false));
            HttpRequest httpReq = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:11434/api/generate"))
                    .timeout(Duration.ofSeconds(14))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            HttpResponse<String> resp = client.send(httpReq, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                Map<String, Object> outer = parseObject(resp.body());
                String raw = String.valueOf(outer.getOrDefault("response", "")).trim();
                int s = raw.indexOf('{');
                int e = raw.lastIndexOf('}');
                if (s >= 0 && e > s) {
                    Map<String, Object> parsed = parseObject(raw.substring(s, e + 1));
                    String qText = String.valueOf(parsed.getOrDefault("question", "")).trim();
                    if (qText.length() > 20 && parsed.containsKey("answer")) {
                        parsed.put("source", "ollama:qwen3:4b");
                        parsed.put("syllabusTopicId", tid);
                        parsed.put("topicName", meta.get("name"));
                        parsed.put("section", meta.get("section"));
                        parsed.put("subject", meta.get("subject"));
                        parsed.put("syllabusStatus", meta.get("status"));
                        parsed.put("marks", 2);
                        parsed.put("negativeMarks", "MCQ".equals(String.valueOf(parsed.get("type"))) ? 0.66 : 0.0);
                        parsed.put("difficulty", "Hard");
                        parsed.put("estimatedSeconds", 140);
                        parsed.put("questionId", "OLLAMA-" + System.currentTimeMillis());
                        parsed.put("predictionRationale", rationale);
                        if ("NAT".equalsIgnoreCase(String.valueOf(parsed.get("type"))) && parsed.get("answer") instanceof Number) {
                            double val = ((Number) parsed.get("answer")).doubleValue();
                            double tol = Math.max(0.05, Math.abs(val) * 0.01);
                            parsed.put("acceptedRange", List.of(round2(val - tol), round2(val + tol)));
                        }
                        return parsed;
                    }
                }
            }
        } catch (Exception ignored) {
            // Fall through gracefully to verified parameterized engine
        }
        return null;
    }

    private static Map<String, Object> genVectorCalculusNat(Random r) {
        int a = r.nextInt(4) + 2; // 2..5
        int b = r.nextInt(5) + 1; // 1..5
        int c = r.nextInt(4) + 2; // 2..5
        int px = r.nextInt(3) + 1;
        int py = r.nextInt(3) + 1;
        int pz = r.nextInt(3) + 1;
        // F = (a x^2 y) i + (b y z) j + (c x z^2) k -> div F = 2a x y + b z + 2c x z
        int ans = 2 * a * px * py + b * pz + 2 * c * px * pz;
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", "BT-S1-CA-01-04");
        q.put("type", "NAT");
        q.put("marks", 2);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Hard");
        q.put("estimatedSeconds", 120);
        q.put("source", "ai-archetype-engine");
        q.put("question", "In a continuous bioreactor flow field, the velocity vector is F(x,y,z) = ("
                + a + "x^2 y)i + (" + b + "yz)j + (" + c + "xz^2)k. Compute the divergence div(F) at the point ("
                + px + ", " + py + ", " + pz + ") (enter as an integer).");
        q.put("options", List.of());
        q.put("answer", ans);
        q.put("acceptedRange", List.of((double) ans, (double) ans));
        q.put("formulas", List.of("div(F) = dFx/dx + dFy/dy + dFz/dz"));
        q.put("stepByStep", List.of(
                "dFx/dx = d(" + a + "x^2 y)/dx = " + (2 * a) + "xy",
                "dFy/dy = d(" + b + "yz)/dy = " + b + "z",
                "dFz/dz = d(" + c + "xz^2)/dz = " + (2 * c) + "xz",
                "At (" + px + "," + py + "," + pz + "): " + (2 * a * px * py) + " + " + (b * pz) + " + " + (2 * c * px * pz) + " = " + ans));
        q.put("explanation", "Summing partial derivatives gives 2(" + a + ")(" + px + ")(" + py + ") + " + b + "(" + pz + ") + 2(" + c + ")(" + px + ")(" + pz + ") = " + ans + ".");
        q.put("trapAlert", "Divergence outputs a SCALAR (sum of partials), whereas gradient/curl output vectors. Do not square the components.");
        return q;
    }

    private static Map<String, Object> genBayesianNat(Random r) {
        int[] prevOpts = {1, 2, 4, 5, 10};
        int[] sensOpts = {90, 92, 95, 96, 98};
        int[] specOpts = {90, 94, 95, 96, 98};
        int prev = prevOpts[r.nextInt(prevOpts.length)];
        int sens = sensOpts[r.nextInt(sensOpts.length)];
        int spec = specOpts[r.nextInt(specOpts.length)];
        double pD = prev / 100.0;
        double pPosD = sens / 100.0;
        double pPosNoD = (100 - spec) / 100.0;
        double ppv = (pPosD * pD) / (pPosD * pD + pPosNoD * (1.0 - pD)) * 100.0;
        double ans = round2(ppv);

        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", "BT-S1-PS-01-04");
        q.put("type", "NAT");
        q.put("marks", 2);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Hard");
        q.put("estimatedSeconds", 130);
        q.put("source", "ai-archetype-engine");
        q.put("question", "A recombinant ELISA diagnostic assay for a pathogen has sensitivity " + sens
                + "% and specificity " + spec + "%. In a screening cohort where true disease prevalence is "
                + prev + "%, what is the posterior probability (in %, rounded to 2 decimal places) that a randomly tested positive sample is truly infected?");
        q.put("options", List.of());
        q.put("answer", ans);
        q.put("acceptedRange", List.of(round2(ans - 0.15), round2(ans + 0.15)));
        q.put("formulas", List.of("P(D|+) = [P(+|D)*P(D)] / [P(+|D)*P(D) + (1-Spec)*(1-P(D))]"));
        q.put("stepByStep", List.of(
                "Prior P(D) = " + pD + ", True Positive Rate P(+|D) = " + pPosD,
                "False Positive Rate P(+|not D) = 1 - Specificity = " + round2(pPosNoD),
                "Numerator = " + round2(pPosD * pD) + "; Denominator = " + round2(pPosD * pD + pPosNoD * (1 - pD)),
                "Posterior P(D|+) = " + ans + "%"));
        q.put("explanation", "Applying Bayes' theorem: P(D|+) = (" + pPosD + " * " + pD + ") / ((" + pPosD + " * " + pD + ") + (" + round2(pPosNoD) + " * " + round2(1 - pD) + ")) = " + ans + "%.");
        q.put("trapAlert", "Never report sensitivity (" + sens + "%) as PPV! Low prevalence drastically increases false positives relative to true positives.");
        return q;
    }

    private static Map<String, Object> genEigenvalueNat(Random r) {
        int l1 = r.nextInt(5) + 1;     // 1..5
        int l2 = l1 + r.nextInt(4) + 2; // l2 > l1 -> max eigenvalue = l2
        // Construct clean integer matrix A = [[a, b], [c, d]] with trace = l1+l2, det = l1*l2
        int a = l1 + 1;
        int d = l2 - 1;
        // ad - bc = l1*l2 => bc = (l1+1)(l2-1) - l1*l2 = l2 - l1 - 1
        int bc = a * d - l1 * l2;
        int b = 1;
        int c = bc;
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", "BT-S1-LA-01-03");
        q.put("type", "NAT");
        q.put("marks", 2);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Medium");
        q.put("estimatedSeconds", 110);
        q.put("source", "ai-archetype-engine");
        q.put("question", "Consider the 2x2 Jacobian matrix A = [[" + a + ", " + b + "], [" + c + ", " + d
                + "]]. Find the largest eigenvalue (lambda_max) of A (enter as an integer).");
        q.put("options", List.of());
        q.put("answer", l2);
        q.put("acceptedRange", List.of((double) l2, (double) l2));
        q.put("formulas", List.of("lambda^2 - tr(A)*lambda + det(A) = 0", "lambda1 + lambda2 = tr(A), lambda1*lambda2 = det(A)"));
        q.put("stepByStep", List.of(
                "Trace tr(A) = " + a + " + " + d + " = " + (l1 + l2),
                "Determinant det(A) = (" + a + ")(" + d + ") - (" + b + ")(" + c + ") = " + (l1 * l2),
                "Characteristic polynomial: lambda^2 - " + (l1 + l2) + "*lambda + " + (l1 * l2) + " = 0 -> (lambda - " + l1 + ")(lambda - " + l2 + ") = 0",
                "Largest eigenvalue = " + l2));
        q.put("explanation", "From tr(A) = " + (l1 + l2) + " and det(A) = " + (l1 * l2) + ", the eigenvalues are " + l1 + " and " + l2 + ", so lambda_max = " + l2 + ".");
        q.put("trapAlert", "Check determinant sign carefully when c is negative or positive: det = a*d - b*c.");
        return q;
    }

    private static Map<String, Object> genEnzymeInhibitionNat(Random r, String tid) {
        double vmax = (r.nextInt(4) + 2) * 25.0; // 50..125
        double km = (r.nextInt(4) + 1) * 0.5;    // 0.5..2.0 mM
        double s = (r.nextInt(4) + 2) * 1.0;     // 2..5 mM
        double inh = (r.nextInt(3) + 1) * 1.0;   // 1..3 mM
        double ki = (r.nextInt(3) + 1) * 0.5;    // 0.5..1.5 mM
        boolean comp = r.nextBoolean();
        double alpha = 1.0 + inh / ki;
        double v0 = comp ? (vmax * s) / (km * alpha + s) : (vmax * s) / (km + alpha * s);
        double ans = round2(v0);

        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", tid);
        q.put("type", "NAT");
        q.put("marks", 2);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Hard");
        q.put("estimatedSeconds", 130);
        q.put("source", "ai-archetype-engine");
        q.put("question", "An enzyme follows Michaelis-Menten kinetics with Vmax = " + vmax + " uM/min and Km = " + km
                + " mM. In the presence of " + inh + " mM of a " + (comp ? "competitive" : "uncompetitive")
                + " inhibitor (Ki = " + ki + " mM) at substrate [S] = " + s + " mM, what is the initial velocity v0 (in uM/min, rounded to 2 decimals)?");
        q.put("options", List.of());
        q.put("answer", ans);
        q.put("acceptedRange", List.of(round2(ans - 0.1), round2(ans + 0.1)));
        q.put("formulas", List.of(
                "alpha = 1 + [I]/Ki",
                comp ? "Competitive: v0 = (Vmax * [S]) / (alpha*Km + [S])" : "Uncompetitive: v0 = (Vmax * [S]) / (Km + alpha*[S])"));
        q.put("stepByStep", List.of(
                "Inhibition factor alpha = 1 + " + inh + "/" + ki + " = " + round2(alpha),
                comp ? "Apparent Km = alpha * Km = " + round2(alpha * km) + " mM; Vmax unchanged"
                     : "Both Km and Vmax divide by alpha -> denominator = Km + alpha*[S] = " + round2(km + alpha * s),
                "v0 = (" + vmax + " * " + s + ") / denominator = " + ans + " uM/min"));
        q.put("explanation", "Using alpha = " + round2(alpha) + " for " + (comp ? "competitive" : "uncompetitive") + " inhibition yields v0 = " + ans + " uM/min.");
        q.put("trapAlert", "Competitive multiplies Km by alpha; Uncompetitive divides BOTH Vmax and Km by alpha (multiplying [S] term in denominator by alpha).");
        return q;
    }

    private static Map<String, Object> genThieleCstrNat(Random r) {
        double tau = (r.nextInt(4) + 2) * 1.5; // 3.0..7.5 h
        double k = (r.nextInt(4) + 2) * 0.2;   // 0.4..1.0 h^-1
        double da = round2(k * tau);
        double conv = round2((da / (1.0 + da)) * 100.0);

        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", "BT-S4-BE-01-02");
        q.put("type", "NAT");
        q.put("marks", 2);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Medium");
        q.put("estimatedSeconds", 110);
        q.put("source", "ai-archetype-engine");
        q.put("question", "A first-order enzymatic conversion (rate constant k = " + round2(k)
                + " h^-1) operates at steady state in an ideal mixed-flow bioreactor (CSTR) with space time tau = "
                + round2(tau) + " h. Calculate the percentage substrate conversion (rounded to 2 decimal places).");
        q.put("options", List.of());
        q.put("answer", conv);
        q.put("acceptedRange", List.of(round2(conv - 0.15), round2(conv + 0.15)));
        q.put("formulas", List.of("Damkohler number Da = k * tau", "Ideal CSTR 1st-order conversion X = Da / (1 + Da)"));
        q.put("stepByStep", List.of(
                "Compute Damkohler number Da = k * tau = " + round2(k) + " * " + round2(tau) + " = " + da,
                "For CSTR, X = Da / (1 + Da) = " + da + " / " + round2(1.0 + da),
                "Percentage conversion = " + conv + "%"));
        q.put("explanation", "For a 1st-order CSTR, Da = " + da + " gives fractional conversion " + da + "/(1+" + da + ") = " + conv + "%.");
        q.put("trapAlert", "Do NOT use the PFR formula (1 - exp(-k*tau)) for a mixed-flow reactor (CSTR); CSTR conversion is always lower.");
        return q;
    }

    private static Map<String, Object> genChemostatNat(Random r) {
        double muMax = 0.4 + r.nextInt(5) * 0.1; // 0.4..0.8 h^-1
        double ks = (r.nextInt(3) + 1) * 0.2;    // 0.2..0.6 g/L
        double s0 = (r.nextInt(4) + 2) * 5.0;    // 10..25 g/L
        double dCrit = round3(muMax * s0 / (ks + s0));

        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", "BT-S4-BE-01-03");
        q.put("type", "NAT");
        q.put("marks", 2);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Medium");
        q.put("estimatedSeconds", 100);
        q.put("source", "ai-archetype-engine");
        q.put("question", "A continuous chemostat is fed with sterile substrate S0 = " + s0 + " g/L. The microorganism follows Monod kinetics with mu_max = "
                + round2(muMax) + " h^-1 and Ks = " + round2(ks) + " g/L. Assuming negligible cell death, calculate the washout (critical) dilution rate D_crit in h^-1 (rounded to 3 decimals).");
        q.put("options", List.of());
        q.put("answer", dCrit);
        q.put("acceptedRange", List.of(round3(dCrit - 0.005), round3(dCrit + 0.005)));
        q.put("formulas", List.of("D_crit = mu_max * S0 / (Ks + S0)"));
        q.put("stepByStep", List.of(
                "At washout, residual substrate S approaches feed concentration S0 = " + s0 + " g/L",
                "D_crit = (" + round2(muMax) + " * " + s0 + ") / (" + round2(ks) + " + " + s0 + ") = " + dCrit + " h^-1"));
        q.put("explanation", "Evaluating Monod specific growth rate at S = S0 yields D_crit = " + dCrit + " h^-1.");
        q.put("trapAlert", "D_crit is slightly LESS than mu_max unless S0 >> Ks. Never simply enter mu_max without checking Ks.");
        return q;
    }

    private static Map<String, Object> genSterilizationNat(Random r) {
        int vol = (r.nextInt(4) + 1) * 1000;       // 1000..4000 L
        int concPow = 5 + r.nextInt(2);            // 10^5 or 10^6 spores/mL
        double kd = round2(1.2 + r.nextInt(4) * 0.4); // 1.2..2.4 min^-1
        // N0 = vol * 1000 mL * 10^concPow spores, Nf = 10^-3 -> Del = ln(vol * 10^(concPow+6))
        double n0 = vol * 1000.0 * Math.pow(10.0, concPow);
        double nf = 1e-3;
        double del = Math.log(n0 / nf);
        double timeMin = round2(del / kd);

        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", "BT-S4-UD-01-01");
        q.put("type", "NAT");
        q.put("marks", 2);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Hard");
        q.put("estimatedSeconds", 140);
        q.put("source", "ai-archetype-engine");
        q.put("question", "A " + vol + " L batch bioreactor contains fermentation medium with an initial spore load of 10^"
                + concPow + " spores/mL. If the thermal death rate constant at 121 C is kd = " + kd
                + " min^-1, calculate the holding time (in minutes, rounded to 2 decimal places) required to reduce contamination probability to 10^-3 viable spores in the entire fermenter.");
        q.put("options", List.of());
        q.put("answer", timeMin);
        q.put("acceptedRange", List.of(round2(timeMin - 0.15), round2(timeMin + 0.15)));
        q.put("formulas", List.of("N0 = V(mL) * C0", "Del = ln(N0 / Nf)", "t = Del / kd"));
        q.put("stepByStep", List.of(
                "Convert " + vol + " L to " + (vol * 1000) + " mL -> total initial spores N0 = " + (vol * 1000L) + " * 10^" + concPow,
                "Target Nf = 10^-3 -> Del = ln(N0 / 10^-3) = " + round2(del),
                "Holding time t = Del / kd = " + round2(del) + " / " + kd + " = " + timeMin + " min"));
        q.put("explanation", "Total initial spores N0 = " + (vol / 1000) + "*10^" + (concPow + 6) + " gives Del = " + round2(del) + " and t = " + timeMin + " min.");
        q.put("trapAlert", "Unit trap: concentration is per mL while fermenter volume is in Liters (1 L = 1000 mL)!");
        return q;
    }

    private static Map<String, Object> genPidOvershootNat(Random r, String tid) {
        double[] zetas = {0.25, 0.30, 0.35, 0.40, 0.45, 0.50, 0.60};
        double zeta = zetas[r.nextInt(zetas.length)];
        double osPct = round2(100.0 * Math.exp(-Math.PI * zeta / Math.sqrt(1.0 - zeta * zeta)));

        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", tid);
        q.put("type", "NAT");
        q.put("marks", 2);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Medium");
        q.put("estimatedSeconds", 110);
        q.put("source", "ai-archetype-engine");
        q.put("question", "A dissolved-oxygen feedback control loop behaves as an underdamped second-order system with damping coefficient zeta = "
                + zeta + ". Following a unit step setpoint change, calculate the percentage overshoot (%, rounded to 2 decimal places).");
        q.put("options", List.of());
        q.put("answer", osPct);
        q.put("acceptedRange", List.of(round2(osPct - 0.2), round2(osPct + 0.2)));
        q.put("formulas", List.of("% Overshoot = 100 * exp(-pi * zeta / sqrt(1 - zeta^2))"));
        q.put("stepByStep", List.of(
                "Exponent = -pi * " + zeta + " / sqrt(1 - " + round2(zeta * zeta) + ")",
                "% Overshoot = 100 * exp(...) = " + osPct + "%"));
        q.put("explanation", "Evaluating 100*exp(-pi*zeta/sqrt(1-zeta^2)) at zeta = " + zeta + " yields " + osPct + "%.");
        q.put("trapAlert", "Decay ratio uses -2*pi*zeta in the exponent; single-peak Overshoot uses -pi*zeta (and multiply by 100 for %).");
        return q;
    }

    private static Map<String, Object> genHardyWeinbergNat(Random r) {
        int[] bases = {40, 50, 70, 100, 200};
        int b = bases[r.nextInt(bases.length)];
        int k = b * b; // exact rational q = 1/b
        double qFreq = 1.0 / b;
        double pFreq = 1.0 - qFreq;
        double carrierPct = round2(2.0 * pFreq * qFreq * 100.0);

        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", "BT-S3-GE-01-04");
        q.put("type", "NAT");
        q.put("marks", 2);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Medium");
        q.put("estimatedSeconds", 95);
        q.put("source", "ai-archetype-engine");
        q.put("question", "An autosomal recessive metabolic disorder occurs in 1 out of every " + k
                + " newborns in a population in Hardy-Weinberg equilibrium. What percentage (%) of individuals in this population are asymptomatic heterozygous carriers (round to 2 decimal places)?");
        q.put("options", List.of());
        q.put("answer", carrierPct);
        q.put("acceptedRange", List.of(round2(carrierPct - 0.05), round2(carrierPct + 0.05)));
        q.put("formulas", List.of("p + q = 1", "p^2 + 2pq + q^2 = 1", "Carrier frequency = 2pq"));
        q.put("stepByStep", List.of(
                "Affected frequency q^2 = 1/" + k + " -> q = 1/" + b + " = " + round3(qFreq),
                "Normal allele frequency p = 1 - q = " + round3(pFreq),
                "Heterozygous carriers 2pq = 2 * " + round3(pFreq) + " * " + round3(qFreq) + " -> " + carrierPct + "%"));
        q.put("explanation", "Taking q = sqrt(1/" + k + ") = " + round3(qFreq) + " and p = " + round3(pFreq) + " gives 2pq = " + carrierPct + "%.");
        q.put("trapAlert", "Do not confuse allele frequency q with disease prevalence q^2, and remember the factor of 2 in 2pq!");
        return q;
    }

    private static Map<String, Object> genDeep2027Msq(Random r, String tid) {
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", tid);
        q.put("type", "MSQ");
        q.put("marks", 2);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Hard");
        q.put("estimatedSeconds", 120);
        q.put("source", "ai-archetype-engine");

        List<String> trues = new ArrayList<>();
        List<String> falses = new ArrayList<>();
        String stem;
        String trap;
        List<String> formulas = List.of();

        if ("BT-S2-MB-02-03".equals(tid)) {
            stem = "With reference to bacterial Two-Component Systems (TCS) and Quorum Sensing (NEW in GATE BT 2027), which of the following statements is/are CORRECT?";
            trues.add("Sensor histidine kinases undergo ATP-dependent autophosphorylation on a conserved histidine residue upon stimulus perception.");
            trues.add("The phosphoryl group is transferred directly from the histidine of the sensor kinase to a conserved aspartate residue on the response regulator receiver domain.");
            trues.add("Many Gram-negative bacteria coordinate population-wide gene expression using diffusible acyl-homoserine lactone (AHL) autoinducers.");
            falses.add("In canonical bacterial TCS, the phosphoryl group is transferred from a serine kinase directly to a tyrosine residue on DNA polymerase.");
            falses.add("Quorum sensing requires eukaryotic-like GPCR heterotrimers on the outer membrane lipopolysaccharide layer.");
            trap = "MSQ partial credit does NOT exist in GATE! Canonical TCS relies on His -> Asp phosphotransfer (not Ser/Thr/Tyr).";
            formulas = List.of("Sensor (His-P) -> Response Regulator (Asp-P) -> DNA-binding modulation");
        } else if ("BT-S5-PB-01-01".equals(tid)) {
            stem = "Regarding cellular totipotency, cell fate transition, and plant organogenesis (NEW in GATE BT 2027), which of the following statements is/are TRUE?";
            trues.add("A high auxin-to-cytokinin molar ratio in standard MS medium preferentially stimulates adventitious root organogenesis from callus.");
            trues.add("WUSCHEL and WOX homeodomain transcription factors govern stem-cell niche maintenance during de novo shoot meristem specification.");
            trues.add("Somatic embryogenesis produces bipolar structures possessing both a shoot pole and a root pole without vascular connection to parent callus.");
            falses.add("In vitro organogenesis can only be induced from haploid microspores and never from differentiated mesophyll protoplasts.");
            falses.add("Abscisic acid (ABA) acts as the sole primary trigger replacing both auxin and cytokinin for direct caulogenesis in all angiosperms.");
            trap = "Distinguish unipolar organogenesis (shoot OR root bud with vascular connection to callus) from bipolar somatic embryogenesis.";
            formulas = List.of("High Auxin/Cytokinin -> Rhizogenesis | Low Auxin/Cytokinin -> Caulogenesis");
        } else {
            stem = "Which of the following statements accurately characterize non-cell autonomous signalling and intercellular communication in multicellular eukaryotes (NEW in GATE BT 2027)?";
            trues.add("In non-cell autonomous signalling, a signal generated by a donor cell alters gene expression or developmental fate in distinct receiving cells lacking that signal's transcription.");
            trues.add("Plasmodesmata in plants and gap junctions / cytonemes / secreted morphogens (like Hedgehog or Wingless) mediate non-cell autonomous patterning.");
            trues.add("Genetic mosaic (chimera) clonal analysis helps distinguish cell-autonomous factors from non-cell autonomous diffusible signals.");
            falses.add("Non-cell autonomous signalling strictly excludes paracrine peptide ligands and refers exclusively to intracellular mitochondrial retrograde flow.");
            falses.add("Juxtacrine Notch-Delta signalling requires full systemic endocrine circulation through the hepatic portal vein.");
            trap = "Do not conflate cell-autonomous (defect strictly confined to mutant clone) with non-cell autonomous (adjacent wild-type cells affected or rescued).";
            formulas = List.of("Donor cell signal -> Extracellular/symplastic transport -> Recipient cell fate change");
        }

        // Build 4 options picking 2-3 trues + remainder falses and shuffle cleanly
        int trueTake = trues.size() >= 3 && r.nextBoolean() ? 3 : 2;
        Collections.shuffle(trues, r);
        Collections.shuffle(falses, r);
        List<Map.Entry<String, Boolean>> pool = new ArrayList<>();
        for (int i = 0; i < trueTake; i++) pool.add(Map.entry(trues.get(i), true));
        for (int i = 0; i < 4 - trueTake; i++) pool.add(Map.entry(falses.get(i), false));
        Collections.shuffle(pool, r);

        List<String> options = new ArrayList<>();
        List<Integer> ansIdx = new ArrayList<>();
        StringBuilder exp = new StringBuilder();
        for (int i = 0; i < pool.size(); i++) {
            options.add(pool.get(i).getKey());
            if (pool.get(i).getValue()) {
                ansIdx.add(i);
                exp.append("Option ").append((char) ('A' + i)).append(" is correct. ");
            } else {
                exp.append("Option ").append((char) ('A' + i)).append(" is false/trap. ");
            }
        }
        q.put("question", stem);
        q.put("options", options);
        q.put("answer", ansIdx);
        q.put("formulas", formulas);
        q.put("stepByStep", List.of("Evaluate each biochemical/developmental mechanism against IITM 2027 syllabus principles.", exp.toString().trim()));
        q.put("explanation", exp.toString().trim());
        q.put("trapAlert", trap);
        return q;
    }

    private static Map<String, Object> genSynthesizedTopicVariant(
            Random r, String tid, Map<String, Object> meta, List<Map<String, Object>> allQuestions) {
        List<Map<String, Object>> matching = allQuestions.stream()
                .filter(x -> tid.equals(x.get("syllabusTopicId")))
                .collect(Collectors.toList());
        String topicName = meta != null ? String.valueOf(meta.get("name")) : tid;
        @SuppressWarnings("unchecked")
        List<Object> subtopics = meta != null && meta.get("subtopics") instanceof List
                ? (List<Object>) meta.get("subtopics") : List.of("Core Principles");
        String focusSub = String.valueOf(subtopics.get(r.nextInt(subtopics.size())));

        if (!matching.isEmpty()) {
            Map<String, Object> anchor = matching.get(r.nextInt(matching.size()));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("syllabusTopicId", tid);
            out.put("type", anchor.getOrDefault("type", "MCQ"));
            out.put("marks", anchor.getOrDefault("marks", 2));
            out.put("negativeMarks", anchor.getOrDefault("negativeMarks", 0.66));
            out.put("difficulty", anchor.getOrDefault("difficulty", "Hard"));
            out.put("estimatedSeconds", anchor.getOrDefault("estimatedSeconds", 110));
            out.put("source", "ai-synthesizer");
            out.put("question", "[High-Yield Concept Focus: " + focusSub + "] " + anchor.get("question"));
            out.put("options", anchor.getOrDefault("options", List.of()));
            out.put("answer", anchor.get("answer"));
            if (anchor.containsKey("acceptedRange")) out.put("acceptedRange", anchor.get("acceptedRange"));
            out.put("formulas", anchor.getOrDefault("formulas", List.of()));
            out.put("explanation", anchor.getOrDefault("explanation", "Verify unit consistency and core concept relationships for " + topicName + "."));
            out.put("stepByStep", List.of(
                    "Anchor Topic: " + topicName + " -> Subtopic: " + focusSub,
                    String.valueOf(anchor.getOrDefault("explanation", "Analyze the limiting principle carefully."))));
            out.put("trapAlert", "Watch out for unit conversions, boundary assumptions, and MSQ multi-true options in " + topicName + ". Toggle 'Local Qwen3-4B' if Ollama is running for fresh LLM-authored stems.");
            return out;
        }

        // Pure subtopic conceptual MSQ fallback if topic has 0 bank items yet
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("syllabusTopicId", tid);
        out.put("type", "MCQ");
        out.put("marks", 1);
        out.put("negativeMarks", 0.33);
        out.put("difficulty", "Medium");
        out.put("estimatedSeconds", 75);
        out.put("source", "ai-synthesizer");
        out.put("question", "In GATE Biotechnology 2027 preparation for '" + topicName
                + "', which study strategy best eliminates conceptual error on '" + focusSub + "'?");
        out.put("options", List.of(
                "Derive governing mechanism, boundary conditions, and units from first principles (" + focusSub + ")",
                "Rely solely on memorized final constants without checking assumptions",
                "Ignore removed vs newly added 2027 syllabus tags",
                "Skip time-tracked error classification"));
        out.put("answer", 0);
        out.put("formulas", List.of());
        out.put("explanation", "First-principles mastery of " + focusSub + " under " + topicName + " prevents trap errors on IITM 2027 MSQ/NAT twists.");
        out.put("stepByStep", List.of("Connect subtopic '" + focusSub + "' to upstream/downstream mechanisms.", "Practice under 90-second timer and review in Mistake Notebook."));
        out.put("trapAlert", "Start Ollama (qwen3:4b) locally or pick one of the 19 high-risk mathematical/conceptual archetypes for live numeric problems.");
        return out;
    }

    private static List<Map<String, Object>> buildParameterizedNatMathDrill(int count) throws IOException {
        Random rnd = java.util.concurrent.ThreadLocalRandom.current();
        List<Map<String, Object>> activeTopics = loadActiveSyllabusTopics();
        Map<String, Map<String, Object>> metaById = new HashMap<>();
        for (Map<String, Object> t : activeTopics) {
            metaById.put(String.valueOf(t.get("syllabusTopicId")), t);
        }

        List<Map<String, Object>> drill = new ArrayList<>();
        int target = Math.max(5, Math.min(30, count));
        for (int i = 0; i < target; i++) {
            Map<String, Object> q;
            switch (i % 15) {
                case 0: q = genVectorCalculusNat(rnd); break;
                case 1: q = genBayesianNat(rnd); break;
                case 2: q = genEigenvalueNat(rnd); break;
                case 3: q = genFirstOrderOdeNat(rnd); break;
                case 4: q = genSimpsonIntegrationNat(rnd); break;
                case 5: q = genPoissonNat(rnd); break;
                case 6: q = genEnzymeInhibitionNat(rnd, "BT-S4-BE-01-01"); break;
                case 7: q = genThieleCstrNat(rnd); break;
                case 8: q = genChemostatNat(rnd); break;
                case 9: q = genDoublingTimeNat(rnd); break;
                case 10: q = genSterilizationNat(rnd); break;
                case 11: q = genCentrifugeRcfNat(rnd); break;
                case 12: q = genPidOvershootNat(rnd, "BT-S4-PC-01-01"); break;
                case 13: q = genBioenergeticsDgNat(rnd); break;
                default: q = genHardyWeinbergNat(rnd); break;
            }
            long qId = GENERATED_ID_SEQ.incrementAndGet();
            String tid = String.valueOf(q.get("syllabusTopicId"));
            Map<String, Object> meta = metaById.get(tid);
            q.put("id", qId);
            q.put("questionCode", "NAT-GEN-" + (i + 1) + "-" + (qId % 1000));
            q.put("questionOrigin", "PARAMETERIZED_NAT_DRILL");
            q.put("estimatedTimeSeconds", q.getOrDefault("estimatedSeconds", 120));
            if (meta != null) {
                q.put("section", meta.get("section"));
                q.put("subject", meta.get("subject"));
                q.put("topic", meta.get("name"));
                q.put("syllabusStatus", meta.get("status"));
            } else {
                q.putIfAbsent("section", "Engineering Mathematics");
                q.putIfAbsent("subject", "Quantitative NAT");
                q.putIfAbsent("topic", tid);
                q.putIfAbsent("syllabusStatus", "RETAINED");
            }
            if (q.get("trapAlert") != null) {
                q.put("misconceptions", List.of(String.valueOf(q.get("trapAlert"))));
            }
            synchronized (GENERATED_QUESTION_CACHE) {
                if (GENERATED_QUESTION_CACHE.size() > 600) {
                    Iterator<Long> it = GENERATED_QUESTION_CACHE.keySet().iterator();
                    for (int k = 0; k < 150 && it.hasNext(); k++) {
                        it.next();
                        it.remove();
                    }
                }
                GENERATED_QUESTION_CACHE.put(qId, new LinkedHashMap<>(q));
            }
            drill.add(q);
        }
        return drill;
    }

    private static Map<String, Object> genFirstOrderOdeNat(Random r) {
        int a = r.nextInt(3) + 1;       // 1..3
        int b = (r.nextInt(4) + 2) * a; // steady state b/a = 2..5
        int c = r.nextInt(4);           // initial y(0)
        int t = r.nextInt(2) + 1;       // 1 or 2
        double yT = (double) b / a + (c - (double) b / a) * Math.exp(-a * t);
        double ans = round2(yT);

        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", "BT-S1-DE-01-01");
        q.put("type", "NAT");
        q.put("marks", 2);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Hard");
        q.put("estimatedSeconds", 120);
        q.put("source", "ai-archetype-engine");
        q.put("question", "A metabolite concentration y(t) obeys the first-order ODE dy/dt + " + a + "y = " + b
                + " with initial condition y(0) = " + c + ". Calculate y(" + t + ") (round to 2 decimal places).");
        q.put("options", List.of());
        q.put("answer", ans);
        q.put("acceptedRange", List.of(round2(ans - 0.05), round2(ans + 0.05)));
        q.put("formulas", List.of("y(t) = (b/a) + (y(0) - b/a)*exp(-a*t)"));
        q.put("stepByStep", List.of(
                "Integrating factor e^(" + a + "t); steady-state y_ss = " + b + "/" + a + " = " + (b / a),
                "y(" + t + ") = " + (b / a) + " + (" + c + " - " + (b / a) + ")*e^(-" + (a * t) + ") = " + ans));
        q.put("explanation", "Solving dy/dt + " + a + "y = " + b + " yields y(t) = " + (b / a) + " + (" + (c - b / a) + ")exp(-" + a + "t) -> y(" + t + ") = " + ans + ".");
        q.put("trapAlert", "Do not drop the constant term b/a when applying initial value y(0) = " + c + ".");
        return q;
    }

    private static Map<String, Object> genSimpsonIntegrationNat(Random r) {
        int a = r.nextInt(3) + 1;
        int b = r.nextInt(4) + 1;
        double y0 = b;
        double y1 = a * 1 + b;
        double y2 = a * 4 + b;
        double y3 = a * 9 + b;
        double y4 = a * 16 + b;
        double integral = (1.0 / 3.0) * (y0 + 4.0 * (y1 + y3) + 2.0 * y2 + y4);
        double ans = round2(integral);

        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", "BT-S1-NM-01-02");
        q.put("type", "NAT");
        q.put("marks", 2);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Medium");
        q.put("estimatedSeconds", 110);
        q.put("source", "ai-archetype-engine");
        q.put("question", "Measured bioreactor oxygen uptake rate r(t) (mmol/L/h) at t = 0, 1, 2, 3, 4 h is ["
                + (int) y0 + ", " + (int) y1 + ", " + (int) y2 + ", " + (int) y3 + ", " + (int) y4
                + "]. Estimate total oxygen consumed from t = 0 to 4 h using Simpson's 1/3 rule (round to 2 decimals).");
        q.put("options", List.of());
        q.put("answer", ans);
        q.put("acceptedRange", List.of(round2(ans - 0.1), round2(ans + 0.1)));
        q.put("formulas", List.of("I = (h/3)*[y0 + 4(y1 + y3) + 2*y2 + y4]"));
        q.put("stepByStep", List.of(
                "Step size h = 1.0 h with n = 4 subintervals",
                "I = (1/3)*[" + (int) y0 + " + 4(" + (int) (y1 + y3) + ") + 2(" + (int) y2 + ") + " + (int) y4 + "] = " + ans));
        q.put("explanation", "Applying Simpson's 1/3 quadrature gives " + ans + " mmol/L.");
        q.put("trapAlert", "Coefficients inside Simpson's 1/3 rule alternate 1, 4, 2, 4, 1 — NOT 1, 2, 2, 2, 1 (Trapezoidal).");
        return q;
    }

    private static Map<String, Object> genPoissonNat(Random r) {
        double[] lambdas = {0.2, 0.3, 0.4, 0.5, 0.6, 0.8};
        double lam = lambdas[r.nextInt(lambdas.length)];
        double ans = round3(1.0 - Math.exp(-lam));

        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", "BT-S1-PS-01-02");
        q.put("type", "NAT");
        q.put("marks", 1);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Medium");
        q.put("estimatedSeconds", 85);
        q.put("source", "ai-archetype-engine");
        q.put("question", "Microbial colonies appear randomly on agar plates following a Poisson distribution with mean lambda = "
                + lam + " colonies per plate. What is the probability that a randomly inspected plate contains AT LEAST ONE colony (round to 3 decimal places)?");
        q.put("options", List.of());
        q.put("answer", ans);
        q.put("acceptedRange", List.of(round3(ans - 0.005), round3(ans + 0.005)));
        q.put("formulas", List.of("P(X >= 1) = 1 - P(X = 0) = 1 - exp(-lambda)"));
        q.put("stepByStep", List.of(
                "P(X = 0) = e^(-" + lam + ") = " + round3(Math.exp(-lam)),
                "P(X >= 1) = 1 - P(X = 0) = " + ans));
        q.put("explanation", "Complement of zero occurrences gives 1 - exp(-" + lam + ") = " + ans + ".");
        q.put("trapAlert", "'At least one' is 1 - P(0), NOT P(X = 1) = lambda*exp(-lambda)!");
        return q;
    }

    private static Map<String, Object> genDoublingTimeNat(Random r) {
        double x0 = 0.25 + r.nextInt(3) * 0.25; // 0.25, 0.50, 0.75
        double mult = 3.0 + r.nextInt(6);       // 3x..8x growth
        double x1 = round2(x0 * mult);
        double dt = 4.0 + r.nextInt(5);         // 4..8 h
        double mu = Math.log(x1 / x0) / dt;
        double td = round2(Math.log(2.0) / mu);

        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", "BT-S4-BE-01-03");
        q.put("type", "NAT");
        q.put("marks", 2);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Medium");
        q.put("estimatedSeconds", 100);
        q.put("source", "ai-archetype-engine");
        q.put("question", "During exponential growth in batch culture, dry biomass increases from " + x0 + " g/L to "
                + x1 + " g/L in " + dt + " hours. Calculate the biomass doubling time td (in hours, rounded to 2 decimals).");
        q.put("options", List.of());
        q.put("answer", td);
        q.put("acceptedRange", List.of(round2(td - 0.08), round2(td + 0.08)));
        q.put("formulas", List.of("mu = ln(X1/X0)/t", "td = ln(2)/mu"));
        q.put("stepByStep", List.of(
                "mu = ln(" + x1 + "/" + x0 + ") / " + dt + " = " + round3(mu) + " h^-1",
                "td = 0.6931 / " + round3(mu) + " = " + td + " h"));
        q.put("explanation", "Computing specific growth rate mu = " + round3(mu) + " h^-1 yields doubling time td = " + td + " h.");
        q.put("trapAlert", "Use natural logarithm (ln), NOT log10, or maintain consistent log base on both numerator and denominator.");
        return q;
    }

    private static Map<String, Object> genCentrifugeRcfNat(Random r) {
        int[] radii = {6, 8, 10, 12};
        int[] rpms = {5000, 6000, 8000, 10000, 12000};
        int rad = radii[r.nextInt(radii.length)];
        int rpm = rpms[r.nextInt(rpms.length)];
        int rcf = (int) Math.round(1.118e-5 * rad * rpm * rpm);

        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", "BT-S4-UD-01-02");
        q.put("type", "NAT");
        q.put("marks", 1);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Medium");
        q.put("estimatedSeconds", 85);
        q.put("source", "ai-archetype-engine");
        q.put("question", "An ultracentrifuge rotor of average radius r = " + rad + " cm operates at " + rpm
                + " rpm. Compute the Relative Centrifugal Force (RCF, in multiples of g, rounded to the nearest integer). Use RCF = 1.118e-5 * r(cm) * N^2.");
        q.put("options", List.of());
        q.put("answer", rcf);
        q.put("acceptedRange", List.of((double) (rcf - 10), (double) (rcf + 10)));
        q.put("formulas", List.of("RCF (x g) = 1.118 * 10^-5 * r(cm) * (RPM)^2"));
        q.put("stepByStep", List.of(
                "RCF = 1.118e-5 * " + rad + " * (" + rpm + ")^2 = " + rcf + " x g"));
        q.put("explanation", "Substituting r = " + rad + " cm and N = " + rpm + " rpm gives RCF = " + rcf + " g.");
        q.put("trapAlert", "Formula constant 1.118e-5 specifically requires radius r in CENTIMETERS (not meters).");
        return q;
    }

    private static Map<String, Object> genBioenergeticsDgNat(Random r) {
        double[] dg0Opts = {-30.5, -20.5, -14.2, 12.5};
        double[] qOpts = {0.01, 0.1, 10.0, 100.0};
        double dg0 = dg0Opts[r.nextInt(dg0Opts.length)];
        double qRatio = qOpts[r.nextInt(qOpts.length)];
        double rtKj = 8.314 * 298.0 / 1000.0; // 2.47757 kJ/mol
        double ans = round2(dg0 + rtKj * Math.log(qRatio));

        Map<String, Object> q = new LinkedHashMap<>();
        q.put("syllabusTopicId", "BT-S2-BC-02-03");
        q.put("type", "NAT");
        q.put("marks", 2);
        q.put("negativeMarks", 0.0);
        q.put("difficulty", "Hard");
        q.put("estimatedSeconds", 120);
        q.put("source", "ai-archetype-engine");
        q.put("question", "A coupled metabolic reaction at T = 298 K has standard biochemical free energy change dG0' = "
                + dg0 + " kJ/mol. When the mass-action ratio [Products]/[Reactants] = " + qRatio
                + ", compute the actual free energy change dG' (in kJ/mol, rounded to 2 decimal places). Use R = 8.314 J/(mol K).");
        q.put("options", List.of());
        q.put("answer", ans);
        q.put("acceptedRange", List.of(round2(ans - 0.15), round2(ans + 0.15)));
        q.put("formulas", List.of("dG' = dG0' + R*T*ln([Products]/[Reactants])"));
        q.put("stepByStep", List.of(
                "RT = 8.314 * 298 / 1000 = " + round3(rtKj) + " kJ/mol",
                "dG' = " + dg0 + " + (" + round3(rtKj) + ")*ln(" + qRatio + ") = " + ans + " kJ/mol"));
        q.put("explanation", "Since dG0' is in kJ/mol, convert RT from J/mol to kJ/mol (" + round3(rtKj) + "), yielding dG' = " + ans + " kJ/mol.");
        q.put("trapAlert", "Biggest biochem trap: R = 8.314 is in JOULES while dG0' is in KILOJOULES — divide RT by 1000!");
        return q;
    }

    private static double round3(double v) { return Math.round(v * 1000.0) / 1000.0; }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseObject(String json) {
        Object val = new JsonParser(json).parseValue();
        return val instanceof Map ? (Map<String, Object>) val : new LinkedHashMap<>();
    }

    private static class JsonParser {
        private final String s;
        private int pos = 0;
        JsonParser(String s) { this.s = s != null ? s : ""; }

        Object parseValue() {
            skipWs();
            if (pos >= s.length()) return null;
            char c = s.charAt(pos);
            if (c == '{') return parseObject();
            if (c == '[') return parseArray();
            if (c == '"') return parseString();
            if (c == 't' || c == 'f') return parseBoolean();
            if (c == 'n') { pos += 4; return null; }
            return parseNumber();
        }

        Map<String, Object> parseObject() {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; skipWs();
            if (pos < s.length() && s.charAt(pos) == '}') { pos++; return map; }
            while (pos < s.length()) {
                skipWs();
                String key = parseString();
                skipWs();
                if (pos < s.length() && s.charAt(pos) == ':') pos++;
                Object val = parseValue();
                map.put(key, val);
                skipWs();
                if (pos < s.length() && s.charAt(pos) == ',') { pos++; continue; }
                if (pos < s.length() && s.charAt(pos) == '}') { pos++; break; }
                break;
            }
            return map;
        }

        List<Object> parseArray() {
            List<Object> list = new ArrayList<>();
            pos++; skipWs();
            if (pos < s.length() && s.charAt(pos) == ']') { pos++; return list; }
            while (pos < s.length()) {
                list.add(parseValue());
                skipWs();
                if (pos < s.length() && s.charAt(pos) == ',') { pos++; continue; }
                if (pos < s.length() && s.charAt(pos) == ']') { pos++; break; }
                break;
            }
            return list;
        }

        String parseString() {
            StringBuilder sb = new StringBuilder();
            if (pos < s.length() && s.charAt(pos) == '"') pos++;
            while (pos < s.length()) {
                char c = s.charAt(pos++);
                if (c == '"') break;
                if (c == '\\' && pos < s.length()) {
                    char esc = s.charAt(pos++);
                    if (esc == 'n') sb.append('\n');
                    else if (esc == 'r') sb.append('\r');
                    else if (esc == 't') sb.append('\t');
                    else if (esc == 'u' && pos + 4 <= s.length()) {
                        sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                        pos += 4;
                    } else sb.append(esc);
                } else {
                    sb.append(c);
                }
            }
            return sb.toString();
        }

        Boolean parseBoolean() {
            if (s.startsWith("true", pos)) { pos += 4; return Boolean.TRUE; }
            pos += 5; return Boolean.FALSE;
        }

        Number parseNumber() {
            int start = pos;
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (Character.isDigit(c) || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') pos++;
                else break;
            }
            String numStr = s.substring(start, pos);
            if (numStr.isEmpty()) return 0;
            if (numStr.contains(".") || numStr.contains("e") || numStr.contains("E")) {
                return Double.parseDouble(numStr);
            }
            return Long.parseLong(numStr);
        }

        void skipWs() {
            while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++;
        }
    }

    private static String toJson(Object obj) {
        if (obj == null) return "null";
        if (obj instanceof Boolean || obj instanceof Number) return obj.toString();
        if (obj instanceof String) return "\"" + escapeJson((String) obj) + "\"";
        if (obj instanceof Map) {
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<?, ?> e : ((Map<?, ?>) obj).entrySet()) {
                if (!first) sb.append(",");
                first = false;
                sb.append("\"").append(escapeJson(String.valueOf(e.getKey()))).append("\":").append(toJson(e.getValue()));
            }
            return sb.append("}").toString();
        }
        if (obj instanceof Collection) {
            StringBuilder sb = new StringBuilder("[");
            boolean first = true;
            for (Object item : (Collection<?>) obj) {
                if (!first) sb.append(",");
                first = false;
                sb.append(toJson(item));
            }
            return sb.append("]").toString();
        }
        return "\"" + escapeJson(obj.toString()) + "\"";
    }

    private static String escapeJson(String str) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < str.length(); i++) {
            char c = str.charAt(i);
            if (c == '"') sb.append("\\\"");
            else if (c == '\\') sb.append("\\\\");
            else if (c == '\n') sb.append("\\n");
            else if (c == '\r') sb.append("\\r");
            else if (c == '\t') sb.append("\\t");
            else sb.append(c);
        }
        return sb.toString();
    }
}
