package fr.flowershop.configserver.integration.application;

import org.junit.jupiter.api.Tag;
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
import org.springframework.http.MediaType;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

@SpringBootTest(properties = {
		"spring.cloud.config.server.native.search-locations=classpath:/config-fixtures/",
		"spring.security.user.name=config-test",
		"spring.security.user.password=test-only-password",
		"encrypt.key=test-only-encryption-key",
		"flowershop.monitoring.enabled=true",
		"flowershop.monitoring.username=monitoring-test",
		"flowershop.monitoring.password=monitoring-test-password",
})
@AutoConfigureMockMvc
@ActiveProfiles("native")
@Tag("integration")
class ConfigServerApplicationIntegrationTest {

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

	@Test
	void rejectsEncryptionWithoutAuthentication() throws Exception {
		mockMvc.perform(post("/encrypt")
						.contentType(MediaType.TEXT_PLAIN)
						.content("test-only-secret"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsDecryptionWithoutAuthentication() throws Exception {
		mockMvc.perform(post("/decrypt")
						.contentType(MediaType.TEXT_PLAIN)
						.content("test-only-ciphertext"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void encryptsAndDecryptsWithAuthentication() throws Exception {
		String plaintext = "test-only-secret+with-special-characters";

		String encrypted = mockMvc.perform(post("/encrypt")
						.with(httpBasic("config-test", "test-only-password"))
						.contentType(MediaType.TEXT_PLAIN)
						.content(plaintext))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();

		assertFalse(encrypted.isBlank());
		assertNotEquals(plaintext, encrypted);

		mockMvc.perform(post("/decrypt")
						.with(httpBasic("config-test", "test-only-password"))
						.contentType(MediaType.TEXT_PLAIN)
						.content(encrypted))
				.andExpect(status().isOk())
				.andExpect(content().string(plaintext));
	}

	@Test
	void rejectsMetricsWithoutAuthentication() throws Exception {
		mockMvc.perform(get("/actuator/prometheus"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void allowsMetricsWithMonitoringCredentials() throws Exception {
		mockMvc.perform(get("/actuator/prometheus")
						.with(httpBasic(
								"monitoring-test",
								"monitoring-test-password"
						)))
				.andExpect(status().isOk());
	}

	@Test
	void rejectsMetricsWithInvalidMonitoringPassword() throws Exception {
		mockMvc.perform(get("/actuator/prometheus")
						.with(httpBasic(
								"monitoring-test",
								"incorrect-password"
						)))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsConfigurationCredentialsOnMetricsEndpoint() throws Exception {
		mockMvc.perform(get("/actuator/prometheus")
						.with(httpBasic(
								"config-test",
								"test-only-password"
						)))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsMonitoringCredentialsOnConfigurationEndpoint() throws Exception {
		mockMvc.perform(get("/log-service/default")
						.with(httpBasic(
								"monitoring-test",
								"monitoring-test-password"
						)))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsMonitoringCredentialsOnDecryptionEndpoint() throws Exception {
		mockMvc.perform(post("/decrypt")
						.with(httpBasic(
								"monitoring-test",
								"monitoring-test-password"
						))
						.contentType(MediaType.TEXT_PLAIN)
						.content("test-only-ciphertext"))
				.andExpect(status().isUnauthorized());
	}
}