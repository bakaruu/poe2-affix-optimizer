package dev.bakaru.affixoptimizer.api;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

    static final String GGG_NOTICE = "This product isn't affiliated with or endorsed by Grinding Gear Games in any way.";

    @Bean
    OpenAPI openApi() {
        return new OpenAPI().info(new Info()
                .title("PoE2 Affix Optimizer")
                .version("0.1.0")
                .description("Finds the best prefixes and suffixes for a Path of Exile 2 build, using Path of "
                        + "Building (PoE2) as the calculation engine.\n\n" + GGG_NOTICE)
                .license(new License().name("See repository")));
    }
}
