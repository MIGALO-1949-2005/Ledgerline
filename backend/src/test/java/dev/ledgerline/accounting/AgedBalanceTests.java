package dev.ledgerline.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import dev.ledgerline.accounting.AgedBalanceService.AgedBalance;
import dev.ledgerline.accounting.AgedBalanceService.Due;
import dev.ledgerline.accounting.AgedBalanceService.Side;

@SpringBootTest
@AutoConfigureMockMvc
class AgedBalanceTests {

	private static final LocalDate TODAY = LocalDate.of(2026, 10, 30);

	@Autowired
	private MockMvc mockMvc;

	@Test
	void lateDaysFallInThirtyDaySlices() {
		assertThat(AgedBalanceService.bucket(TODAY, TODAY)).isZero(); // échéance aujourd'hui : pas encore en retard
		assertThat(AgedBalanceService.bucket(TODAY.plusDays(10), TODAY)).isZero();
		assertThat(AgedBalanceService.bucket(TODAY.minusDays(1), TODAY)).isEqualTo(1);
		assertThat(AgedBalanceService.bucket(TODAY.minusDays(30), TODAY)).isEqualTo(1);
		assertThat(AgedBalanceService.bucket(TODAY.minusDays(31), TODAY)).isEqualTo(2);
		assertThat(AgedBalanceService.bucket(TODAY.minusDays(90), TODAY)).isEqualTo(3);
		assertThat(AgedBalanceService.bucket(TODAY.minusDays(91), TODAY)).isEqualTo(4);
	}

	@Test
	void onePerPartnerTheBiggestDebtFirstWithTotals() {
		AgedBalance b = AgedBalanceService.build(Side.CLIENTS, TODAY, List.of(
				new Due("Client Exemple Alpha", TODAY.plusDays(5), new BigDecimal("100.00")),
				new Due("Client Exemple Beta", TODAY.minusDays(100), new BigDecimal("500.00")),
				new Due("Client Exemple Alpha", TODAY.minusDays(45), new BigDecimal("250.50"))));
		assertThat(b.rows()).extracting(AgedBalanceService.Row::partner).containsExactly("Client Exemple Beta", "Client Exemple Alpha");
		assertThat(b.rows().get(1).buckets()).containsExactly("100.00", "0.00", "250.50", "0.00", "0.00");
		assertThat(b.rows().get(1).total()).isEqualTo("350.50");
		assertThat(b.rows().get(1).documents()).isEqualTo(2);
		assertThat(b.totals()).containsExactly("100.00", "0.00", "250.50", "0.00", "500.00");
		assertThat(b.total()).isEqualTo("850.50");
	}

	@Test
	void onlyAdminsSeeItAndExcelGetsACsv() throws Exception {
		mockMvc.perform(get("/api/accounting/aged-balance").param("side", "CLIENTS")
			.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.labels.length()").value(5))
			.andExpect(jsonPath("$.totals.length()").value(5));
		mockMvc.perform(get("/api/accounting/aged-balance").param("side", "FOURNISSEURS")
			.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL"))))
			.andExpect(status().isForbidden());
		String csv = mockMvc.perform(get("/api/accounting/aged-balance.csv").param("side", "FOURNISSEURS")
			.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
			.andExpect(status().isOk())
			.andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("balance-agee-fournisseurs")))
			.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(csv).contains("Fournisseur;Documents;Non échu;1 à 30 j;31 à 60 j;61 à 90 j;Plus de 90 j;Total");
		assertThat(csv).contains("Total au ");
	}

}
