package dev.ledgerline.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import dev.ledgerline.BusinessRuleException;

// Vraie base locale ; @Transactional annule chaque test (y compris la clôture). L'année 2019 est fabriquée ici :
// aucune donnée d'exemple n'y existe, c'est donc la première année à clôturer.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ClosingTests {

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private Bookkeeper bookkeeper;

	private long sourceId = -8_000_000;

	// Une écriture faite à la main : [compte, débit, crédit] par ligne.
	private void entry(String date, String[]... lines) {
		long id = jdbc.queryForObject("""
				INSERT INTO journal_entry (journal, entry_date, label, source_type, source_id)
				VALUES ('OD', ?, 'Test clôture', 'PAIEMENT', ?) RETURNING id""", Long.class, LocalDate.parse(date), sourceId--);
		for (int i = 0; i < lines.length; i++) {
			jdbc.update("INSERT INTO journal_line (entry_id, position, account_code, debit, credit) VALUES (?, ?, ?, ?, ?)",
					id, i + 1, lines[i][0], new BigDecimal(lines[i][1]), new BigDecimal(lines[i][2]));
		}
	}

	// 2019 : une vente de 1 000 HT (1 200 TTC) et un achat de 400 HT : bénéfice de 600.
	private void year2019() {
		entry("2019-03-01", new String[] { "3421", "1200", "0" }, new String[] { "7111", "0", "1000" },
				new String[] { "4455", "0", "200" });
		entry("2019-05-01", new String[] { "6111", "400", "0" }, new String[] { "4411", "0", "400" });
	}

	private ResultActions close(int year) throws Exception {
		return mockMvc.perform(post("/api/accounting/closings").with(ADMIN).param("year", String.valueOf(year)));
	}

	private List<Map<String, Object>> lines(String sourceType, int year) {
		return jdbc.queryForList("""
				SELECT l.account_code, l.debit, l.credit, e.entry_date FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE e.source_type = ? AND e.source_id = ? ORDER BY l.position""", sourceType, year);
	}

	private static void line(Map<String, Object> line, String account, String debit, String credit) {
		assertThat(line.get("account_code")).isEqualTo(account);
		assertThat((BigDecimal) line.get("debit")).isEqualByComparingTo(debit);
		assertThat((BigDecimal) line.get("credit")).isEqualByComparingTo(credit);
	}

	@Test
	void closingMovesTheResultToRetainedEarningsAndKeepsTheYearReadable() throws Exception {
		year2019();
		mockMvc.perform(get("/api/accounting/closings").with(ADMIN)).andExpect(jsonPath("$.next").value(2019));

		close(2019).andExpect(status().isOk())
			.andExpect(jsonPath("$.year").value(2019))
			.andExpect(jsonPath("$.result").value("600.00"));

		// 31/12/2019 : les comptes 6 et 7 sont remis à zéro, le bénéfice va en 1191.
		List<Map<String, Object>> closing = lines("CLOTURE", 2019);
		assertThat(closing).hasSize(3);
		line(closing.get(0), "6111", "0", "400");
		line(closing.get(1), "7111", "1000", "0");
		line(closing.get(2), "1191", "0", "600");
		assertThat(closing.get(0).get("entry_date").toString()).isEqualTo("2019-12-31");
		// 01/01/2020 : le résultat part en report à nouveau.
		List<Map<String, Object>> allocation = lines("AFFECTATION", 2019);
		line(allocation.get(0), "1191", "600", "0");
		line(allocation.get(1), "1161", "0", "600");
		assertThat(allocation.get(0).get("entry_date").toString()).isEqualTo("2020-01-01");

		// Le CPC de 2019 reste lisible (il ignore la clôture) ; le bilan de fin 2020 montre le report à nouveau.
		mockMvc.perform(get("/api/accounting/income-statement").with(ADMIN).param("from", "2019-01-01").param("to", "2019-12-31"))
			.andExpect(jsonPath("$.netResult").value("600.00"));
		mockMvc.perform(get("/api/accounting/balance-sheet").with(ADMIN).param("at", "2020-12-31"))
			.andExpect(jsonPath("$.liabilities[0].lines[?(@.accountCode == '1161')].amount").value("600.00"))
			.andExpect(jsonPath("$.totalAssets").value("1200.00"))
			.andExpect(jsonPath("$.totalLiabilities").value("1200.00"));
		mockMvc.perform(get("/api/accounting/closings").with(ADMIN))
			.andExpect(jsonPath("$.closed[0].year").value(2019))
			.andExpect(jsonPath("$.next").value(2020));
	}

	@Test
	void aClosedYearIsLocked() throws Exception {
		year2019();
		close(2019).andExpect(status().isOk());
		assertThatThrownBy(() -> bookkeeper.checkOpen(LocalDate.of(2019, 7, 1)))
			.isInstanceOf(BusinessRuleException.class)
			.hasMessage("Exercice 2019 clôturé : plus aucune écriture au 31/12/2019 ou avant.");
		bookkeeper.checkOpen(LocalDate.of(2020, 1, 2)); // l'année suivante reste ouverte
		close(2019).andExpect(status().isConflict()); // pas deux fois
		// Même sans passer par le programme, la base refuse (en dernier : PostgreSQL annule alors la transaction du test).
		assertThatThrownBy(() -> entry("2019-08-01", new String[] { "5141", "1", "0" }, new String[] { "7111", "0", "1" }))
			.hasMessageContaining("Exercice 2019 clôturé");
	}

	@Test
	void yearsCloseInOrderAndOnlyOnceFinished() throws Exception {
		year2019();
		close(2021).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Les exercices se clôturent dans l'ordre : le prochain est 2019."));
		close(2019).andExpect(status().isOk());
		int thisYear = LocalDate.now().getYear();
		for (int y = 2020; y < thisYear; y++) {
			close(y).andExpect(status().isOk()); // années sans écriture d'exemple : clôture sans écriture
		}
		close(thisYear).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("L'exercice %d n'est pas terminé : on le clôture à partir du 1er janvier %d."
				.formatted(thisYear, thisYear + 1)));
		mockMvc.perform(post("/api/accounting/closings").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL")))
			.param("year", "2019")).andExpect(status().isForbidden());
	}

}
