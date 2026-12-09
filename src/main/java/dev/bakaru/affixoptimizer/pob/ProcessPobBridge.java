package dev.bakaru.affixoptimizer.pob;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Real PathOfBuilding-PoE2: a pool of {@code pob.workers} warm LuaJIT processes. Each call borrows one idle
 * process, so up to {@code pob.workers} calculations run at once; other callers wait their turn. A process
 * that dies or times out is replaced on its next use.
 */
public class ProcessPobBridge implements PobBridge, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(ProcessPobBridge.class);

    private final PobProperties props;
    private final JsonMapper jsonMapper;
    private final BlockingQueue<Slot> idle = new LinkedBlockingQueue<>();
    private final List<Slot> slots = new ArrayList<>();
    private final AtomicInteger busy = new AtomicInteger();
    private final AtomicReference<String> lastError = new AtomicReference<>();
    private final AtomicReference<String> pobVersion = new AtomicReference<>();
    private final Timer evaluateTimer;
    private final Timer loadTimer;
    private volatile boolean closed;

    public ProcessPobBridge(PobProperties props, JsonMapper jsonMapper, MeterRegistry meters) {
        this.props = props;
        this.jsonMapper = jsonMapper;
        this.evaluateTimer = Timer.builder("pob.evaluate").description("One PoB calculation with a test item")
                .publishPercentileHistogram().register(meters);
        this.loadTimer = Timer.builder("pob.load").description("Loading a build into one PoB process").register(meters);
        Gauge.builder("pob.workers.busy", busy, AtomicInteger::get).description("PoB processes calculating now")
                .register(meters);
        Gauge.builder("pob.workers.ready", this, ProcessPobBridge::readyWorkers)
                .description("PoB processes started and alive").register(meters);
        for (int i = 1; i <= Math.max(1, props.workers()); i++) {
            Slot slot = new Slot(i);
            slots.add(slot);
            idle.add(slot);
        }
    }

    /** Starts every process in the background, so the app is up while PoB loads (a few seconds each). */
    public void warmUp() {
        for (Slot slot : slots) {
            Thread.ofVirtual().name("pob-start-" + slot.number).start(() -> {
                Slot taken = idle.remove(slot) ? slot : null;
                if (taken == null) {
                    return;
                }
                try {
                    taken.worker();
                } catch (RuntimeException e) {
                    log.warn("PoB worker {} did not start: {}", slot.number, e.getMessage());
                } finally {
                    idle.add(taken);
                }
            });
        }
    }

    @Override
    public LoadedBuild load(PobBuild build) {
        return withWorker(worker -> loadTimer.record(() -> worker.ensureLoaded(build, props.callTimeout())));
    }

    @Override
    public BuildStats evaluate(PobBuild build, String slot, String itemText) {
        return withWorker(worker -> {
            worker.ensureLoaded(build, props.callTimeout());
            return evaluateTimer.record(() -> worker.evaluate(slot, itemText, props.callTimeout()));
        });
    }

    @Override
    public PassiveReport passives(PobBuild build, int maxDistance) {
        return withWorker(worker -> {
            worker.ensureLoaded(build, props.callTimeout());
            return worker.passives(maxDistance, props.callTimeout().multipliedBy(5));
        });
    }

    @Override
    public SupportReport supports(PobBuild build, Integer group) {
        return withWorker(worker -> {
            worker.ensureLoaded(build, props.callTimeout());
            return worker.supports(group, props.callTimeout().multipliedBy(5));
        });
    }

    public int totalWorkers() {
        return slots.size();
    }

    public int readyWorkers() {
        return (int) slots.stream().filter(Slot::isReady).count();
    }

    public int busyWorkers() {
        return busy.get();
    }

    public String lastError() {
        return lastError.get();
    }

    public String pobVersion() {
        return pobVersion.get();
    }

    private <T> T withWorker(Function<PobWorker, T> work) {
        if (closed) {
            throw new PobException("PoB bridge is shut down");
        }
        Slot slot;
        try {
            slot = idle.poll(props.startupTimeout().plus(props.callTimeout()).toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PobException("interrupted while waiting for a free PoB process", e);
        }
        if (slot == null) {
            throw new PobException("no PoB process became free in time");
        }
        busy.incrementAndGet();
        try {
            T result = work.apply(slot.worker());
            lastError.set(null);
            return result;
        } catch (PobException e) {
            lastError.set(e.getMessage());
            slot.dropIfDead();
            throw e;
        } finally {
            busy.decrementAndGet();
            idle.add(slot);
        }
    }

    @Override
    public void close() {
        closed = true;
        slots.forEach(Slot::close);
    }

    /** A place in the pool; holds a process once started. Only touched by the thread that borrowed it. */
    private final class Slot {
        private final int number;
        private volatile PobWorker worker;

        Slot(int number) {
            this.number = number;
        }

        PobWorker worker() {
            if (worker == null || !worker.isAlive()) {
                try {
                    worker = new PobWorker(number, props, jsonMapper);
                    pobVersion.set(worker.pobVersion());
                } catch (PobException e) {
                    lastError.set(e.getMessage());
                    throw e;
                }
            }
            return worker;
        }

        boolean isReady() {
            PobWorker w = worker;
            return w != null && w.isAlive();
        }

        void dropIfDead() {
            PobWorker w = worker;
            if (w != null && !w.isAlive()) {
                worker = null;
            }
        }

        void close() {
            PobWorker w = worker;
            if (w != null) {
                w.close();
            }
        }
    }
}
