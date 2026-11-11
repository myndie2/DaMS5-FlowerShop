package fr.flowershop.promotionservice.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

public abstract class PostgresIntegrationTest {

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        if ("gitlab".equals(System.getenv("PROMOTIONSERVICE_TEST_DB"))) {
            registry.add("spring.datasource.url",
                    () -> "jdbc:postgresql://postgres:5432/promotionservice_ci");
            registry.add("spring.datasource.username",
                    () -> requiredEnvironment("POSTGRES_USER"));
            registry.add("spring.datasource.password",
                    () -> requiredEnvironment("POSTGRES_PASSWORD"));
        } else {
            if ("true".equalsIgnoreCase(System.getenv("GITLAB_CI"))) {
                throw new IllegalStateException(
                        "Configurer PROMOTIONSERVICE_TEST_DB=gitlab dans le job de test.");
            }
            PostgreSQLContainer postgres = LocalDatabase.INSTANCE;
            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", postgres::getUsername);
            registry.add("spring.datasource.password", postgres::getPassword);
        }
    }

    private static String requiredEnvironment(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Variable de test absente : " + name);
        }
        return value;
    }

    private static final class LocalDatabase {

        private static final PostgreSQLContainer INSTANCE = start();

        private static PostgreSQLContainer start() {
            PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.6");
            postgres.start();
            return postgres;
        }
    }
}
