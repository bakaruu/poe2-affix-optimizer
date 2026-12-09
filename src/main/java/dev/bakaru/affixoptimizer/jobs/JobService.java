package dev.bakaru.affixoptimizer.jobs;

import dev.bakaru.affixoptimizer.optimizer.AffixOptimizer;
import dev.bakaru.affixoptimizer.optimizer.OptimizeRequest;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Runs whole optimisations in the background on {@code jobs.threads} platform threads. Finished jobs are kept in
 * memory (the newest {@code jobs.keep}) until the app stops.
 */
@Service
public class JobService {

    private static final Logger log = LoggerFactory.getLogger(JobService.class);

    private final AffixOptimizer optimizer;
    private final ExecutorService executor;
    private final Map<String, Job> jobs = new ConcurrentHashMap<>();
    private final int keep;

    public JobService(AffixOptimizer optimizer, @Value("${jobs.threads:2}") int threads,
                      @Value("${jobs.keep:200}") int keep) {
        this.optimizer = optimizer;
        this.keep = keep;
        ThreadFactory factory = Thread.ofPlatform().name("optimizer-job-", 1).daemon().factory();
        this.executor = Executors.newFixedThreadPool(Math.max(1, threads), factory);
    }

    public Job submit(OptimizeRequest request) {
        String id = UUID.randomUUID().toString();
        Job job = new Job(id, Job.Status.QUEUED, Instant.now(), null, null, null);
        jobs.put(id, job);
        prune();
        executor.submit(() -> {
            jobs.computeIfPresent(id, (k, j) -> j.running());
            try {
                var result = optimizer.optimize(request);
                jobs.computeIfPresent(id, (k, j) -> j.done(result));
            } catch (RuntimeException e) {
                log.warn("job {} failed: {}", id, e.getMessage());
                jobs.computeIfPresent(id, (k, j) -> j.failed(e.getMessage()));
            }
        });
        return job;
    }

    public Optional<Job> get(String id) {
        return Optional.ofNullable(jobs.get(id));
    }

    private void prune() {
        if (jobs.size() <= keep) {
            return;
        }
        jobs.values().stream()
                .filter(j -> j.status() == Job.Status.DONE || j.status() == Job.Status.FAILED)
                .sorted(java.util.Comparator.comparing(Job::created))
                .limit(jobs.size() - keep)
                .forEach(j -> jobs.remove(j.id()));
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
