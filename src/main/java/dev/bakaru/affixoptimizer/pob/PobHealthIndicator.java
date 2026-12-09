package dev.bakaru.affixoptimizer.pob;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/** {@code /actuator/health} component "pob": UP once at least one PoB process is running. */
@Component("pob")
class PobHealthIndicator implements HealthIndicator {

    private final PobBridge bridge;

    PobHealthIndicator(PobBridge bridge) {
        this.bridge = bridge;
    }

    @Override
    public Health health() {
        if (!(bridge instanceof ProcessPobBridge process)) {
            return Health.up().withDetail("mode", "fake").build();
        }
        int ready = process.readyWorkers();
        Health.Builder builder = ready > 0 ? Health.up() : (process.lastError() == null ? Health.unknown() : Health.down());
        builder.withDetail("mode", "process")
                .withDetail("workers", process.totalWorkers())
                .withDetail("ready", ready)
                .withDetail("busy", process.busyWorkers());
        if (process.pobVersion() != null) {
            builder.withDetail("pobVersion", process.pobVersion());
        }
        if (process.lastError() != null) {
            builder.withDetail("lastError", process.lastError());
        }
        return builder.build();
    }
}
