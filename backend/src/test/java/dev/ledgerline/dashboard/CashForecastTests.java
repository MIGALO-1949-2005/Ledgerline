package dev.ledgerline.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import dev.ledgerline.dashboard.CashForecastService.Flow;
import dev.ledgerline.dashboard.CashForecastService.Forecast;

@SpringBootTest
@AutoConfigureMockMvc
class CashForecastTests {

	private static final LocalDate TODAY = LocalDate.of(2026, 10, 30);

	@Autowired
	private MockMvc mockMvc;

	private static Flow flow(int inDays, String amount) {
		return new Flow(TODAY.plusDays(inDays), new BigDecimal(amount));
	}

	@Test
	void weekByWeekTheBalanceFollowsWhatComesInAndGoesOut() {
		Forecast f = CashForecastService.build(TODAY, new BigDecimal("1000"), List.of(
				flow(-20, "-300.00"), // fournisseur déjà en retard : 1re semaine
				flow(3, "500.00"), // client, cette semaine
				flow(7, "-2000.00"), // salaires, 2e semaine
				flow(15, "1200.00"), // client, 3e semaine
				flow(200, "9999.00"))); // trop loin : ignoré
		assertThat(f.opening()).isEqualTo("1000.00");
		assertThat(f.weeks()).hasSize(13);
		assertThat(f.weeks().get(0).from()).isEqualTo(TODAY);
		assertThat(f.weeks().get(0).to()).isEqualTo(TODAY.plusDays(6));
		assertThat(f.weeks().get(0).inflow()).isEqualTo("500.00");
		assertThat(f.weeks().get(0).outflow()).isEqualTo("300.00");
		assertThat(f.weeks().get(0).balance()).isEqualTo("1200.00");
		assertThat(f.weeks().get(1).balance()).isEqualTo("-800.00");
		assertThat(f.weeks().get(1).negative()).isTrue();
		assertThat(f.weeks().get(2).balance()).isEqualTo("400.00");
		assertThat(f.weeks().get(12).balance()).isEqualTo("400.00");
		// Le point le plus bas, et quand : c'est là qu'il faut agir.
		assertThat(f.lowest()).isEqualTo("-800.00");
		assertThat(f.lowestOn()).isEqualTo(TODAY.plusDays(13));
	}

	@Test
	void withNothingPlannedTheBalanceStaysFlat() {
		Forecast f = CashForecastService.build(TODAY, new BigDecimal("250.5"), List.of());
		assertThat(f.weeks()).allMatch(w -> w.balance().equals("250.50") && !w.negative());
		assertThat(f.lowest()).isEqualTo("250.50");
		assertThat(f.lowestOn()).isEqualTo(TODAY);
	}

	@Test
	void onlyAdminsSeeTheForecast() throws Exception {
		mockMvc.perform(get("/api/dashboard/forecast").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.weeks.length()").value(13));
		mockMvc.perform(get("/api/dashboard/forecast").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL"))))
			.andExpect(status().isForbidden());
	}

}
