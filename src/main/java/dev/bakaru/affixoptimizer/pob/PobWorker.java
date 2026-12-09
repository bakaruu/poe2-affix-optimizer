package dev.bakaru.affixoptimizer.pob;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * One LuaJIT process running {@code bridge.lua}. Not thread-safe: {@link ProcessPobBridge} hands each worker to
 * one caller at a time.
 */
class PobWorker implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(PobWorker.class);
    private static final String EOF_MARKER = "\u0000eof";

    private final int number;
    private final JsonMapper jsonMapper;
    private final Process process;
    private final BufferedWriter stdin;
    private final BlockingQueue<String> responses = new LinkedBlockingQueue<>();
    private final String pobVersion;
    private long nextId = 1;
    private String loadedBuildId;
    private LoadedBuild loadedBuild;

    PobWorker(int number, PobProperties props, JsonMapper jsonMapper) {
        this.number = number;
        this.jsonMapper = jsonMapper;
        Path home = Path.of(props.home()).toAbsolutePath().normalize();
        Path src = home.resolve("src");
        Path bridge = Path.of(props.bridgeScript()).toAbsolutePath().normalize();
        if (!src.resolve("HeadlessWrapper.lua").toFile().isFile()) {
            throw new PobException("PathOfBuilding-PoE2 not found at " + home
                    + " (set pob.home, or run scripts/setup-pob.sh)");
        }
        if (!bridge.toFile().isFile()) {
            throw new PobException("bridge script not found at " + bridge + " (set pob.bridge-script)");
        }
        ProcessBuilder pb = new ProcessBuilder(luajitCommand(props.luajit()), bridge.toString()).directory(src.toFile());
        pb.environment().put("LUA_PATH", "../runtime/lua/?.lua;../runtime/lua/?/init.lua;;");
        String cpath = Path.of(props.luaCpath()).isAbsolute() ? props.luaCpath()
                : Path.of("").toAbsolutePath().resolve(props.luaCpath()).toString();
        pb.environment().put("LUA_CPATH", cpath + ";;");
        try {
            process = pb.start();
        } catch (IOException e) {
            throw new PobException("could not start '" + props.luajit() + "': " + e.getMessage()
                    + " (is LuaJIT installed and on PATH? set pob.luajit)", e);
        }
        stdin = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        Thread.ofVirtual().name("pob-" + number + "-out").start(this::readStdout);
        Thread.ofVirtual().name("pob-" + number + "-err").start(this::readStderr);

        Response ready = jsonMapper.readValue(await(0, props.startupTimeout(), "start"), Response.class);
        if (!ready.ok()) {
            close();
            throw new PobException("PoB failed to start: " + ready.error());
        }
        pobVersion = ready.version();
        log.info("PoB worker {} ready (PathOfBuilding-PoE2 {}, pid {})", number, pobVersion, process.pid());
    }

    /** A path with a folder in it is made absolute (the process runs in PoB's src/), a bare name is looked up on PATH. */
    static String luajitCommand(String configured) {
        if (configured.contains("/") || configured.contains("\\")) {
            Path path = Path.of(configured);
            return path.isAbsolute() ? configured : path.toAbsolutePath().normalize().toString();
        }
        return configured;
    }

    String pobVersion() {
        return pobVersion;
    }

    boolean isAlive() {
        return process.isAlive();
    }

    /** Loads the build unless this worker already has it. */
    LoadedBuild ensureLoaded(PobBuild build, Duration timeout) {
        if (build.id().equals(loadedBuildId)) {
            return loadedBuild;
        }
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("cmd", "load");
        req.put("xml", build.xml());
        Response res = call(req, timeout);
        loadedBuildId = build.id();
        BuildInfo info = res.build() == null ? new BuildInfo(null, null, null, null) : res.build();
        loadedBuild = new LoadedBuild(info.className(), info.ascendancy(), info.level(), info.mainSkill(),
                new BuildStats(res.stats()), res.items(), res.skills(), res.points());
        return loadedBuild;
    }

    BuildStats evaluate(String slot, String itemText, Duration timeout) {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("cmd", "evaluate");
        req.put("slot", slot);
        if (itemText != null) {
            req.put("item", itemText);
        }
        return new BuildStats(call(req, timeout).stats());
    }

    PassiveReport passives(int maxDistance, Duration timeout) {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("cmd", "passives");
        req.put("maxDistance", maxDistance);
        PassivesWire w = jsonMapper.readValue(callRaw(req, timeout), PassivesWire.class);
        return new PassiveReport(new BuildStats(w.base()),
                w.add() == null ? List.of() : w.add().stream().map(NodeWire::toOption).toList(),
                w.remove() == null ? List.of() : w.remove().stream().map(NodeWire::toOption).toList(),
                w.points());
    }

    SupportReport supports(Integer group, Duration timeout) {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("cmd", "supports");
        if (group != null) {
            req.put("group", group);
        }
        SupportsWire w = jsonMapper.readValue(callRaw(req, timeout), SupportsWire.class);
        List<SupportReport.CurrentSupport> current = w.supports() == null ? List.of() : w.supports().stream()
                .map(c -> new SupportReport.CurrentSupport(c.index(), c.name(), new BuildStats(c.without()),
                        c.swaps() == null ? List.of() : c.swaps().stream()
                                .map(o -> new SupportReport.SupportOption(o.name(), o.lineage(), new BuildStats(o.result())))
                                .toList()))
                .toList();
        return new SupportReport(new BuildStats(w.base()), w.group(), w.activeSkill(), current);
    }

    private Response call(Map<String, Object> request, Duration timeout) {
        return jsonMapper.readValue(callRaw(request, timeout), Response.class);
    }

    /** Sends a request and returns the raw JSON answer, after checking it is not an error. */
    private String callRaw(Map<String, Object> request, Duration timeout) {
        long id = nextId++;
        request.put("id", id);
        try {
            stdin.write(jsonMapper.writeValueAsString(request));
            stdin.write('\n');
            stdin.flush();
        } catch (IOException e) {
            close();
            throw new PobException("PoB worker " + number + " stopped accepting input", e);
        }
        String line = await(id, timeout, String.valueOf(request.get("cmd")));
        Status status = jsonMapper.readValue(line, Status.class);
        if (!status.ok()) {
            throw new PobException("PoB: " + firstLine(status.error()));
        }
        return line;
    }

    private String await(long id, Duration timeout, String what) {
        long deadline = System.nanoTime() + timeout.toNanos();
        try {
            while (true) {
                long left = deadline - System.nanoTime();
                String line = left > 0 ? responses.poll(left, TimeUnit.NANOSECONDS) : null;
                if (line == null) {
                    close();
                    throw new PobException("PoB worker " + number + " timed out on '" + what + "' after " + timeout);
                }
                if (line == EOF_MARKER) {
                    throw new PobException("PoB worker " + number + " exited (code "
                            + process.waitFor() + ") during '" + what + "'; see the log for its output");
                }
                Status res = jsonMapper.readValue(line, Status.class);
                if (res.id() == null || res.id() == id) {
                    return line;
                }
                log.warn("PoB worker {}: dropping answer to old request {}", number, res.id());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            close();
            throw new PobException("interrupted while waiting for PoB", e);
        }
    }

    private void readStdout() {
        try (BufferedReader reader = process.inputReader(StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("{")) {
                    responses.add(line);
                } else if (!line.isBlank()) {
                    log.debug("pob-{} stdout: {}", number, line);
                }
            }
        } catch (IOException e) {
            log.debug("pob-{} stdout closed: {}", number, e.getMessage());
        } finally {
            responses.add(EOF_MARKER);
        }
    }

    private void readStderr() {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    log.debug("pob-{}: {}", number, line);
                }
            }
        } catch (IOException e) {
            log.debug("pob-{} stderr closed: {}", number, e.getMessage());
        }
    }

    @Override
    public void close() {
        if (process.isAlive()) {
            try {
                stdin.write("{\"cmd\":\"quit\"}\n");
                stdin.flush();
                if (!process.waitFor(2, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            } catch (IOException | InterruptedException e) {
                process.destroyForcibly();
            }
        }
    }

    private static String firstLine(String text) {
        if (text == null) {
            return "unknown error";
        }
        int nl = text.indexOf('\n');
        return nl < 0 ? text : text.substring(0, nl);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Status(Long id, boolean ok, String error) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Response(Long id, boolean ok, String error, String version, BuildInfo build,
                    Map<String, Double> stats, Map<String, String> items, List<SkillGroup> skills,
                    PassivePoints points) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PassivesWire(Map<String, Double> base, List<NodeWire> add, List<NodeWire> remove, PassivePoints points) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record NodeWire(int id, String name, String type, List<String> stats, Integer distance, List<NodeRef> path,
                    Map<String, Double> result) {

        PassiveReport.NodeOption toOption() {
            return new PassiveReport.NodeOption(id, name, type, stats, distance == null ? 0 : distance,
                    path == null ? List.of() : path.stream().map(NodeRef::name).toList(), new BuildStats(result));
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record NodeRef(int id, String name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SupportsWire(Map<String, Double> base, int group, String activeSkill, List<CurrentWire> supports) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CurrentWire(int index, String name, Map<String, Double> without, List<OptionWire> swaps) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record OptionWire(String name, boolean lineage, Map<String, Double> result) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record BuildInfo(String className, String ascendancy, Integer level, String mainSkill) {
    }
}
