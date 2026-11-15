package fr.flowershop.configserver;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.config.server.EnableConfigServer;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import jakarta.servlet.DispatcherType;

@SpringBootApplication
@EnableConfigServer
public class ConfigServerApplication {

	public static void main(String[] args) {
		SpringApplication.run(ConfigServerApplication.class, args);
	}

	// Autorise les sondes et protège la configuration et son rechargement.
	@Bean
	public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		return http
				.csrf(csrf -> csrf
						.ignoringRequestMatchers(
								"/actuator/busrefresh",
								"/encrypt",
								"/decrypt"
						)
				)
				.authorizeHttpRequests(authorize -> authorize
						.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
						.requestMatchers(
								"/actuator/health",
								"/actuator/health/**"
						).permitAll()
						.requestMatchers(
								HttpMethod.POST,
								"/actuator/busrefresh",
								"/encrypt",
								"/decrypt"
						).authenticated()
						.requestMatchers(
								HttpMethod.GET,
								"/{application}/{profile}",
								"/{application}/{profile}/{label}"
						).authenticated()
						.anyRequest().denyAll()
				)
				.httpBasic(Customizer.withDefaults())
				.build();
	}
}