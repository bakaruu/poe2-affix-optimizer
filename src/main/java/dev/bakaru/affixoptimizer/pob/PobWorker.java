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

        Response ready = await(0, props.startupTimeout(), "start");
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
                new BuildStats(res.stats()), res.items());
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

    private Response call(Map<String, Object> request, Duration timeout) {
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
        Response res = await(id, timeout, String.valueOf(request.get("cmd")));
        if (!res.ok()) {
            throw new PobException("PoB: " + firstLine(res.error()));
        }
        return res;
    }

    private Response await(long id, Duration timeout, String what) {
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
                Response res = jsonMapper.readValue(line, Response.class);
                if (res.id() == null || res.id() == id) {
                    return res;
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
    record Response(Long id, boolean ok, String error, String version, BuildInfo build,
                    Map<String, Double> stats, Map<String, String> items) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record BuildInfo(String className, String ascendancy, Integer level, String mainSkill) {
    }
}
