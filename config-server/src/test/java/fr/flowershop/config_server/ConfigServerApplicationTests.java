package fr.flowershop.configserver;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"spring.cloud.config.server.native.search-locations=classpath:/config-fixtures/",
		"spring.security.user.name=config-test",
		"spring.security.user.password=test-only-password"
})
@AutoConfigureMockMvc
@ActiveProfiles("native")
class ConfigServerApplicationTests {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void returnsConfigurationForLogService() throws Exception {
		mockMvc.perform(get("/log-service/default")
						.with(httpBasic("config-test", "test-only-password")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("log-service"))
				.andExpect(jsonPath(
						"$.propertySources[0].source['flowershop.config.test-marker']"
				).value("config-server-test"));
	}

	@Test
	void rejectsConfigurationRequestWithoutAuthentication() throws Exception {
		mockMvc.perform(get("/log-service/default")).andExpect(status().isUnauthorized());
	}

	@Test
	void allowsLivenessProbeWithoutAuthentication() throws Exception {
		mockMvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
	}

	// Une demande de rechargement anonyme doit être refusée.
	@Test
	void rejectsBusRefreshWithoutAuthentication() throws Exception {
		mockMvc.perform(post("/actuator/busrefresh"))
				.andExpect(status().isUnauthorized());
	}

	// Un mot de passe incorrect ne permet pas de lire la configuration.
	@Test
	void rejectsConfigurationRequestWithInvalidPassword() throws Exception {
		mockMvc.perform(get("/log-service/default")
						.with(httpBasic("config-test", "incorrect-password")))
				.andExpect(status().isUnauthorized());
	}
}