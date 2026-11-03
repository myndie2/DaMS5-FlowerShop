package fr.flowershop.configserver;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"spring.cloud.config.server.native.search-locations=classpath:/config-fixtures/"
})
@AutoConfigureMockMvc
@ActiveProfiles("native")
class ConfigServerApplicationTests {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void returnsConfigurationForLogService() throws Exception {
		mockMvc.perform(get("/log-service/default"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("log-service"))
				.andExpect(jsonPath(
						"$.propertySources[0].source['flowershop.config.test-marker']"
				).value("config-server-test"));
	}
}