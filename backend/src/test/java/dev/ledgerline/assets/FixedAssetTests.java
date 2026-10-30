package dev.ledgerline.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

// Vraie base locale ; @Transactional annule chaque test. Les biens déjà saisis sont retirés le temps du test :
// les dotations se passent pour tous les biens à la fois.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FixedAssetTests {

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	private static final int YEAR = LocalDate.now().getYear();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbc;

	@BeforeEach
	void noOtherAsset() {
		jdbc.update("DELETE FROM depreciation");
		jdbc.update("DELETE FROM fixed_asset");
	}

	private ResultActions create(RequestPostProcessor who, LocalDate on, String cost, String vatRate) throws Exception {
		return mockMvc.perform(post("/api/fixed-assets").with(who).contentType(MediaType.APPLICATION_JSON).content("""
				{"name":"Ordinateur portable test","category":"INFORMATIQUE","acquiredOn":"%s","cost":"%s","vatRate":"%s",
				 "usefulLifeYears":3}""".formatted(on, cost, vatRate)));
	}

	private ResultActions depreciate(int year) throws Exception {
		return mockMvc.perform(post("/api/fixed-assets/depreciation").with(ADMIN).param("year", String.valueOf(year)));
	}

	private List<Map<String, Object>> entry(String sourceType) {
		return jdbc.queryForList("""
				SELECT l.account_code, l.debit, l.credit FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE e.source_type = ? AND e.label LIKE '%Ordinateur portable test' ORDER BY l.position""", sourceType);
	}

	private BigDecimal deductible(LocalDate day) throws Exception {
		String body = mockMvc.perform(get("/api/vat").with(ADMIN).param("from", day.toString()).param("to", day.toString()))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return new BigDecimal(JsonPath.read(body, "$.totalDeductible").toString());
	}

	@Test
	void aPurchaseGoesToTheAssetsAndItsVatIsRecoverable() throws Exception {
		LocalDate jan = LocalDate.of(YEAR, 1, 15);
		BigDecimal before = deductible(jan);
		create(ADMIN, jan, "9000.00", "20").andExpect(status().isCreated())
			.andExpect(jsonPath("$.vat").value("1800.00"))
			.andExpect(jsonPath("$.netBookValue").value("9000.00"))
			.andExpect(jsonPath("$.plan.length()").value(3))
			.andExpect(jsonPath("$.plan[0].amount").value("3000.00"))
			.andExpect(jsonPath("$.plan[0].booked").value(false));
		List<Map<String, Object>> lines = entry("IMMO");
		assertThat(lines).extracting(l -> l.get("account_code")).containsExactly("2355", "3455", "5141");
		assertThat((BigDecimal) lines.get(0).get("debit")).isEqualByComparingTo("9000.00");
		assertThat((BigDecimal) lines.get(2).get("credit")).isEqualByComparingTo("10800.00");
		assertThat(deductible(jan).subtract(before)).isEqualByComparingTo("1800.00");
	}

	@Test
	void theYearlyDepreciationIsAChargeAndLowersTheNetValue() throws Exception {
		create(ADMIN, LocalDate.of(YEAR, 1, 15), "9000.00", "20").andExpect(status().isCreated());
		depreciate(YEAR).andExpect(status().isCreated())
			.andExpect(jsonPath("$.assets").value(1))
			.andExpect(jsonPath("$.total").value("3000.00"));
		List<Map<String, Object>> lines = entry("AMORT");
		assertThat(lines).extracting(l -> l.get("account_code")).containsExactly("6193", "2835");
		assertThat((BigDecimal) lines.get(1).get("credit")).isEqualByComparingTo("3000.00");
		mockMvc.perform(get("/api/fixed-assets").with(ADMIN))
			.andExpect(jsonPath("$[0].netBookValue").value("6000.00"))
			.andExpect(jsonPath("$[0].plan[0].booked").value(true));
		// Une seule fois par année, et jamais une année pas encore commencée.
		depreciate(YEAR).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Aucune dotation à passer pour " + YEAR + "."));
		depreciate(YEAR + 1).andExpect(status().isConflict());
	}

	@Test
	void theYearsAreBookedInOrder() throws Exception {
		create(ADMIN, LocalDate.of(YEAR - 1, 6, 1), "9000.00", "20").andExpect(status().isCreated());
		depreciate(YEAR).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Ordinateur portable test : passe d'abord la dotation de " + (YEAR - 1) + "."));
		depreciate(YEAR - 1).andExpect(status().isCreated()).andExpect(jsonPath("$.total").value("1750.00")); // 7 mois
		depreciate(YEAR).andExpect(status().isCreated()).andExpect(jsonPath("$.total").value("3000.00"));
	}

	@Test
	void onlyAdminsAndOnlyValidAssets() throws Exception {
		create(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL")), LocalDate.of(YEAR, 1, 15), "100", "20")
			.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/fixed-assets").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER"))))
			.andExpect(status().isForbidden());
		create(ADMIN, LocalDate.of(YEAR, 1, 15), "100", "15").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Taux de TVA marocain : 0, 7, 10, 14 ou 20 %."));
		create(ADMIN, LocalDate.now().plusDays(1), "100", "20").andExpect(status().isConflict());
		mockMvc.perform(post("/api/fixed-assets").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.name").exists())
			.andExpect(jsonPath("$.cost").exists());
	}

}
