package io.github.miro93.datashare.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jdbc.core.dialect.JdbcDialect;
import org.springframework.data.jdbc.core.dialect.JdbcPostgresDialect;

@Configuration(proxyBeanMethods = false)
class JdbcConfig {

	/**
	 * Dialecte PostgreSQL déclaré explicitement. Sans ce bean, Spring Data JDBC ouvre une
	 * connexion pour deviner le dialecte, y compris pendant la préparation de l'image native
	 * (tâche processAot), où aucune base de données n'est disponible.
	 */
	@Bean
	JdbcDialect jdbcDialect() {
		return JdbcPostgresDialect.INSTANCE;
	}

}
