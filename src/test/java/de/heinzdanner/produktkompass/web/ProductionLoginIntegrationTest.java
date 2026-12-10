package de.heinzdanner.produktkompass.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles({"local", "prod"})
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:production-login-${random.uuid};DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.mail.host=localhost",
        "spring.jpa.show-sql=false",
        "produktkompass.security.recovery.base-url=https://catalog.example.org",
        "produktkompass.security.recovery.from=no-reply@example.org"
})
class ProductionLoginIntegrationTest {
    @Autowired private WebApplicationContext context;

    @Test
    void productionDoesNotExposeDemoCredentialsEvenWithAnotherActiveProfile() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        for (String path : new String[]{"/login", "/login?mode=register"}) {
            var result = mvc.perform(get(path)).andExpect(status().isOk()).andReturn();
            assertThat(result.getModelAndView().getModel()).containsEntry("showDemoAdmin", false);
            assertThat(result.getResponse().getContentAsString()).doesNotContain("Demo-Admin", "admin123");
        }
    }
}
