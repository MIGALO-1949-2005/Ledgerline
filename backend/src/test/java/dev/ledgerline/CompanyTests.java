package dev.ledgerline;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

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

}
