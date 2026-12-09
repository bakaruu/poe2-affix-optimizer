package dev.bakaru.affixoptimizer.pob;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
class PobConfig {

    private static final Logger log = LoggerFactory.getLogger(PobConfig.class);

    @Bean
    PobBridge pobBridge(PobProperties props, JsonMapper jsonMapper, MeterRegistry meters) {
        if (props.mode() == PobProperties.Mode.FAKE) {
            log.warn("pob.mode=fake: stats come from FakePobBridge, not from Path of Building");
            return new FakePobBridge();
        }
        ProcessPobBridge bridge = new ProcessPobBridge(props, jsonMapper, meters);
        bridge.warmUp();
        return bridge;
    }
}
