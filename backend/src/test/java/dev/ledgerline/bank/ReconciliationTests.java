package dev.ledgerline.bank;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;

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

// Vraie base locale ; @Transactional annule chaque test. Tout se passe en 2031, où il n'y a aucune donnée d'exemple
// au relevé (les écritures 5141 d'exemple, plus anciennes, restent simplement « non pointées »).
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ReconciliationTests {

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private BankStatementLineRepository statement;

	private long virement;

	private long reglement;

	private long cheque;

	private long encaissement1;

	private long sourceId = -9_000_000;

	// En comptabilité (5141) : un virement reçu, un fournisseur payé, un chèque remis le 30/01,
	// et deux encaissements identiques de 250 (le pointage automatique ne doit pas choisir au hasard).
	// À la banque : les mêmes, plus 5,00 de frais que la comptabilité ne connaît pas encore ; le chèque n'arrive que le 02/02.
	@BeforeEach
	void data() {
		virement = bank("2031-01-02", "1200.00");
		reglement = bank("2031-01-03", "-300.00");
		cheque = bank("2031-01-30", "500.00");
		encaissement1 = bank("2031-01-10", "250.00");
		bank("2031-01-11", "250.00");
		line("2031-01-02", "TEST-RAP VIREMENT CLIENT", "1200.00");
		line("2031-01-04", "TEST-RAP VIREMENT FOURNISSEUR", "-300.00");
		line("2031-01-03", "TEST-RAP FRAIS", "-5.00");
		line("2031-01-12", "TEST-RAP REMISE ESPECES", "250.00");
		line("2031-02-02", "TEST-RAP REMISE CHEQUE", "500.00");
	}

	// Une écriture 5141 (et sa contrepartie) ; renvoie l'id de la ligne 5141. Montant positif = argent entré en banque.
	private long bank(String date, String amount) {
		BigDecimal a = new BigDecimal(amount);
		long entry = jdbc.queryForObject("""
				INSERT INTO journal_entry (journal, entry_date, label, source_type, source_id)
				VALUES ('BQ', ?, 'Test rapprochement', 'PAIEMENT', ?) RETURNING id""", Long.class, LocalDate.parse(date), sourceId--);
		long id = jdbc.queryForObject("""
				INSERT INTO journal_line (entry_id, position, account_code, debit, credit) VALUES (?, 1, '5141', ?, ?) RETURNING id""",
				Long.class, entry, a.max(BigDecimal.ZERO), a.negate().max(BigDecimal.ZERO));
		jdbc.update("INSERT INTO journal_line (entry_id, position, account_code, debit, credit) VALUES (?, 2, '3421', ?, ?)",
				entry, a.negate().max(BigDecimal.ZERO), a.max(BigDecimal.ZERO));
		return id;
	}

	private void line(String date, String label, String amount) {
		statement.save(new BankStatementLine(LocalDate.parse(date), label, new BigDecimal(amount)));
	}

	private long statementId(String label) {
		return jdbc.queryForObject("SELECT id FROM bank_statement_line WHERE label = ?", Long.class, label);
	}

	private ResultActions match(String label, long journalLineId) throws Exception {
		return mockMvc.perform(post("/api/bank/statement/" + statementId(label) + "/match").with(ADMIN)
			.contentType(MediaType.APPLICATION_JSON).content("{\"journalLineId\":" + journalLineId + "}"));
	}

	private ResultActions reconciliation(String at) throws Exception {
		return mockMvc.perform(get("/api/bank/reconciliation").with(ADMIN).param("at", at));
	}

	@Test
	void autoMatchTakesOnlyTheObviousPairs() throws Exception {
		// Virement, règlement et chèque (3 jours d'écart) : un seul candidat chacun. Les 250 : deux candidats, on n'y touche pas.
		mockMvc.perform(post("/api/bank/auto-match").with(ADMIN).param("at", "2031-02-28"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.matched").value(3));
		mockMvc.perform(get("/api/bank/statement").with(ADMIN).param("from", "2031-01-01").param("to", "2031-02-28"))
			.andExpect(jsonPath("$[?(@.label == 'TEST-RAP REMISE ESPECES')].matched").value(false))
			.andExpect(jsonPath("$[?(@.label == 'TEST-RAP FRAIS')].matched").value(false))
			.andExpect(jsonPath("$[?(@.label == 'TEST-RAP REMISE CHEQUE')].matched").value(true));
	}

	@Test
	void theReconciliationExplainsTheGapAtAGivenDate() throws Exception {
		mockMvc.perform(post("/api/bank/auto-match").with(ADMIN).param("at", "2031-02-28")).andExpect(status().isOk());
		match("TEST-RAP REMISE ESPECES", encaissement1).andExpect(status().isOk()).andExpect(jsonPath("$.matched").value(true));

		// Au 31/01 : la banque n'a pas encore crédité le chèque, et la comptabilité ne connaît pas les frais.
		// La base locale peut déjà contenir un relevé plus ancien : on part de son solde.
		BigDecimal before = jdbc.queryForObject(
				"SELECT coalesce(sum(amount), 0) FROM bank_statement_line WHERE value_date < '2031-01-01'", BigDecimal.class);
		reconciliation("2031-01-31").andExpect(status().isOk())
			.andExpect(jsonPath("$.statementBalance").value(before.add(new BigDecimal("1145.00")).setScale(2).toPlainString())) // + 1200 − 300 − 5 + 250
			.andExpect(jsonPath("$.unmatchedStatement[*].label").value(hasItem("TEST-RAP FRAIS")))
			.andExpect(jsonPath("$.unmatchedStatement[*].label").value(not(hasItem("TEST-RAP REMISE ESPECES"))))
			.andExpect(jsonPath("$.unmatchedStatement[*].label").value(not(hasItem("TEST-RAP VIREMENT CLIENT"))))
			.andExpect(jsonPath("$.unmatchedBook[*].id").value(hasItem((int) cheque)))
			.andExpect(jsonPath("$.unmatchedBook[*].id").value(not(hasItem((int) virement))))
			.andExpect(jsonPath("$.reconciled").value(true));
		// Au 28/02 : le chèque est arrivé, il n'est plus en attente.
		reconciliation("2031-02-28")
			.andExpect(jsonPath("$.unmatchedBook[*].id").value(not(hasItem((int) cheque))))
			.andExpect(jsonPath("$.reconciled").value(true));
	}

	// Les 5,00 de frais : seule la banque les connaît. Un clic crée l'écriture 6147 / 5141 et la pointe.
	@Test
	void aBankOnlyOperationIsBookedThenMatched() throws Exception {
		long frais = statementId("TEST-RAP FRAIS");
		book(frais, "7381").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Une sortie d'argent se passe en 6147 (frais) ou 6311 (agios)."));
		book(frais, "6147").andExpect(status().isOk()).andExpect(jsonPath("$.matched").value(true));
		book(frais, "6147").andExpect(status().isConflict());

		var lines = jdbc.queryForList("""
				SELECT l.account_code, l.debit, l.credit FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE e.source_type = 'RELEVE' AND e.source_id = ? ORDER BY l.position""", frais);
		org.assertj.core.api.Assertions.assertThat(lines).hasSize(2);
		org.assertj.core.api.Assertions.assertThat(lines.get(0).get("account_code")).isEqualTo("6147");
		org.assertj.core.api.Assertions.assertThat((BigDecimal) lines.get(0).get("debit")).isEqualByComparingTo("5.00");
		org.assertj.core.api.Assertions.assertThat(lines.get(1).get("account_code")).isEqualTo("5141");
		org.assertj.core.api.Assertions.assertThat((BigDecimal) lines.get(1).get("credit")).isEqualByComparingTo("5.00");
		reconciliation("2031-01-31")
			.andExpect(jsonPath("$.unmatchedStatement[*].label").value(not(hasItem("TEST-RAP FRAIS"))))
			.andExpect(jsonPath("$.reconciled").value(true));
	}

	private ResultActions book(long statementLineId, String account) throws Exception {
		return mockMvc.perform(post("/api/bank/statement/" + statementLineId + "/book").with(ADMIN)
			.contentType(MediaType.APPLICATION_JSON).content("{\"account\":\"" + account + "\"}"));
	}

	@Test
	void manualMatchingChecksAmountsAndUniqueness() throws Exception {
		match("TEST-RAP VIREMENT CLIENT", reglement)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Montants différents : 1200.00 à la banque, -300.00 en comptabilité."));
		match("TEST-RAP VIREMENT CLIENT", virement).andExpect(status().isOk());
		match("TEST-RAP VIREMENT CLIENT", virement)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Cette opération de la banque est déjà pointée : dépointe-la d'abord."));

		mockMvc.perform(delete("/api/bank/statement/" + statementId("TEST-RAP VIREMENT CLIENT") + "/match").with(ADMIN))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.matched").value(false));
		mockMvc.perform(get("/api/bank/book-lines").with(ADMIN).param("at", "2031-01-31"))
			.andExpect(jsonPath("$[*].id").value(hasItem((int) virement)));
	}

}
