package dev.ledgerline;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

// Une identité légale fausse doit empêcher l'application de démarrer, avant la moindre facture.
class CompanyTests {

	@Configuration
	@EnableConfigurationProperties(Company.class)
	static class Config {
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class)
		.withPropertyValues("ledgerline.company.name=Exemple", "ledgerline.company.address=Rue de l'Exemple",
				"ledgerline.company.tax-id=00000000", "ledgerline.company.trade-register=Casablanca 0",
				"ledgerline.company.professional-tax=00000000");

	@Test
	void aValidIdentityStarts() {
		runner.withPropertyValues("ledgerline.company.ice=000000000000000").run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBean(Company.class).legalLine())
				.isEqualTo("ICE : 000000000000000 · IF : 00000000 · RC : Casablanca 0 · TP : 00000000");
		});
	}

	@Test
	void anIceWithoutFifteenDigitsStopsTheStart() {
		runner.withPropertyValues("ledgerline.company.ice=12345").run(context -> assertThat(context).hasFailed());
	}

	// Les noms écrits dans .env.example et docker-compose.prod.yml arrivent bien jusqu'à Company
	// (Spring traduit LEDGERLINE_COMPANY_TAX_ID en ledgerline.company.tax-id).
	@Test
	void theEnvironmentVariablesOfTheEnvFileReachTheCompany() {
		StandardEnvironment env = new StandardEnvironment();
		env.getPropertySources().addFirst(new SystemEnvironmentPropertySource(
				StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
				Map.of("LEDGERLINE_COMPANY_NAME", "Exemple SARL", "LEDGERLINE_COMPANY_ADDRESS", "1, rue de l'Exemple",
						"LEDGERLINE_COMPANY_ICE", "000000000000042", "LEDGERLINE_COMPANY_TAX_ID", "42",
						"LEDGERLINE_COMPANY_TRADE_REGISTER", "Rabat 42", "LEDGERLINE_COMPANY_PROFESSIONAL_TAX", "4242",
						"LEDGERLINE_COMPANY_PHONE", "+212 5 00 00 00 42", "LEDGERLINE_COMPANY_EMAIL", "contact@exemple.test")));
		Company company = Binder.get(env).bind("ledgerline.company", Company.class).get();
		assertThat(company).isEqualTo(new Company("Exemple SARL", "1, rue de l'Exemple", "000000000000042", "42", "Rabat 42",
				"4242", "+212 5 00 00 00 42", "contact@exemple.test"));
	}

}
