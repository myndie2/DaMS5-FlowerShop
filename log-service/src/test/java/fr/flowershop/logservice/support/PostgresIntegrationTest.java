package fr.flowershop.logservice.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Même suite de tests : PostgreSQL du job GitLab ou Testcontainers en local. */
public abstract class PostgresIntegrationTest {

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        if ("gitlab".equals(System.getenv("LOGSERVICE_TEST_DB"))) {
            // Adresse réservée au service éphémère du job, jamais à la base déployée.
            registry.add("spring.datasource.url",
                    () -> "jdbc:postgresql://postgres:5432/logservice_ci");
            String username = requiredEnvironment("POSTGRES_USER");
            String password = requiredEnvironment("POSTGRES_PASSWORD");
            registry.add("spring.datasource.username", () -> username);
            registry.add("spring.datasource.password", () -> password);
        } else {
            if ("true".equalsIgnoreCase(System.getenv("GITLAB_CI"))) {
                throw new IllegalStateException("Configurer LOGSERVICE_TEST_DB=gitlab dans le job de test.");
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

    // Initialisation différée : aucun conteneur lancé en mode GitLab.
    // Une instance par JVM ; le nettoyage est assuré par Testcontainers/Ryuk.
    private static final class LocalDatabase {
        private static final PostgreSQLContainer INSTANCE = start();

        private static PostgreSQLContainer start() {
            PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.6");
            postgres.start();
            return postgres;
        }
    }
}
