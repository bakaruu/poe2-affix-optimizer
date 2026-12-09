package dev.bakaru.affixoptimizer.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "pob.mode=fake")
@AutoConfigureMockMvc
class ApiTest {

    @Autowired
    MockMvc mvc;

    @Test
    void statsForABuild() throws Exception {
        mvc.perform(post("/api/pob/stats").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"build\":\"<PathOfBuilding2/>\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.values.DPS", notNullValue()))
                .andExpect(jsonPath("$.stats.values.TotalEHP", notNullValue()));
    }

    @Test
    void optimizeARing() throws Exception {
        mvc.perform(post("/api/optimize").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"build":"<PathOfBuilding2/>","slot":"Ring 1","baseType":"Gold Ring",
                                 "itemLevel":82,"profile":"balanced"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mods", hasSize(6)))
                .andExpect(jsonPath("$.itemText", notNullValue()));
    }

    @Test
    void adviseTheWholeBuild() throws Exception {
        mvc.perform(post("/api/advise").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"build":"<PathOfBuilding2><Build/></PathOfBuilding2>","mainSkillGroup":1,
                                 "profile":"balanced","maxEhpLoss":0.03}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mainSkill", is("Fake Fire Arrow")))
                .andExpect(jsonPath("$.skills", hasSize(2)))
                .andExpect(jsonPath("$.top[0].title", notNullValue()))
                .andExpect(jsonPath("$.top[0].why", notNullValue()))
                .andExpect(jsonPath("$.passives[0].kind", notNullValue()))
                .andExpect(jsonPath("$.supports[0].kind", is("SUPPORT")));
        mvc.perform(post("/api/advise").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"build\":\"<PathOfBuilding2/>\",\"maxEhpLoss\":2}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void badInputIsA400() throws Exception {
        mvc.perform(post("/api/optimize").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"build":"<PathOfBuilding2/>","slot":"Ring 1","baseType":"Wooden Spoon","itemLevel":82}"""))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/pob/stats").contentType(MediaType.APPLICATION_JSON).content("{\"build\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void healthShowsPob() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.pob.status", is("UP")));
    }

    @Test
    void backgroundJob() throws Exception {
        String body = mvc.perform(post("/api/jobs").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"build":"<PathOfBuilding2/>","slot":"Ring 2","baseType":"Gold Ring","itemLevel":82}"""))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        String id = body.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
        for (int i = 0; i < 100; i++) {
            String job = mvc.perform(get("/api/jobs/" + id)).andReturn().getResponse().getContentAsString();
            if (job.contains("\"DONE\"")) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("job did not finish");
    }
}
