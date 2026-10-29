package dev.ledgerline.payroll;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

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

// Vraie base locale ; @Transactional annule chaque test. Salariés d'exemple uniquement. Mois payé : mars 2025,
// où aucune donnée d'exemple n'existe.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PayrollTests {

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	private static final YearMonth LAST_MONTH = YearMonth.of(2025, 3);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbc;

	// Les salariés déjà en base (d'exemple, sur le PC) ne sont pas payés par ces tests ; annulé à la fin de chaque test.
	@org.junit.jupiter.api.BeforeEach
	void onlyTheEmployeesOfThisTest() {
		jdbc.update("UPDATE employee SET active = false");
	}

	private ResultActions employee(String json) throws Exception {
		return mockMvc.perform(post("/api/employees").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private long employee(String name, String salary, int dependents, String hiredOn, boolean active) throws Exception {
		String body = employee("""
				{"name":"%s","jobTitle":"Exemple","hiredOn":"%s","baseSalary":"%s","dependents":%d,"active":%b}"""
			.formatted(name, hiredOn, salary, dependents, active)).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.id")).longValue();
	}

	private ResultActions run(YearMonth month) throws Exception {
		return mockMvc.perform(post("/api/payroll/runs").with(ADMIN).param("period", month.toString()));
	}

	private Map<String, Object> slipOf(long employeeId) {
		return jdbc.queryForMap("SELECT id, gross, ir, net FROM payslip WHERE employee_id = ? AND period = ?", employeeId,
				LAST_MONTH.atDay(1));
	}

	@Test
	void aMonthlyRunMakesOnePayslipPerEmployeeAndBooksIt() throws Exception {
		long id = employee("Salarié Exemple Un", "10000", 2, "2020-01-15", true);
		run(LAST_MONTH).andExpect(status().isOk())
			.andExpect(jsonPath("$.payslips[?(@.employeeName == 'Salarié Exemple Un')].net").value("8979.00"))
			.andExpect(jsonPath("$.payslips[?(@.employeeName == 'Salarié Exemple Un')].ir").value("514.80"))
			.andExpect(jsonPath("$.payslips[?(@.employeeName == 'Salarié Exemple Un')].employerCost").value("11772.60"));

		// L'écriture : 10 000 + 1 772,60 de charges ; dues à la CNSS 506,20 + 1 772,60, à l'État 514,80, au salarié 8 979.
		long slip = ((Number) slipOf(id).get("id")).longValue();
		List<Map<String, Object>> lines = jdbc.queryForList("""
				SELECT l.account_code, l.debit, l.credit, e.entry_date FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE e.source_type = 'PAIE' AND e.source_id = ? ORDER BY l.position""", slip);
		assertThat(lines).extracting(l -> l.get("account_code")).containsExactly("6171", "6174", "4441", "4452", "4432");
		assertThat((BigDecimal) lines.get(0).get("debit")).isEqualByComparingTo("10000.00");
		assertThat((BigDecimal) lines.get(1).get("debit")).isEqualByComparingTo("1772.60");
		assertThat((BigDecimal) lines.get(2).get("credit")).isEqualByComparingTo("2278.80");
		assertThat((BigDecimal) lines.get(3).get("credit")).isEqualByComparingTo("514.80");
		assertThat((BigDecimal) lines.get(4).get("credit")).isEqualByComparingTo("8979.00");
		assertThat(lines.get(0).get("entry_date").toString()).isEqualTo(LAST_MONTH.atEndOfMonth().toString());

		// Relancer le même mois ne double rien.
		run(LAST_MONTH).andExpect(jsonPath("$.payslips[?(@.employeeName == 'Salarié Exemple Un')]").isEmpty());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM payslip WHERE employee_id = ?", Integer.class, id)).isOne();
	}

	@Test
	void salariesArePaidThenChargesRemittedOnlyOnce() throws Exception {
		long id = employee("Salarié Exemple Versement", "10000", 2, "2020-01-15", true);
		run(LAST_MONTH).andExpect(status().isOk());
		// Dû : net 8 979 ; CNSS 506,20 (salarié) + 1 772,60 (employeur) = 2 278,80 avant le 10/04 ; IR 514,80 avant le 30/04.
		summary().andExpect(jsonPath("$.netToPay").value("8979.00"))
			.andExpect(jsonPath("$.cnssDue").value("2278.80"))
			.andExpect(jsonPath("$.cnssDeadline").value("2025-04-10"))
			.andExpect(jsonPath("$.irDue").value("514.80"))
			.andExpect(jsonPath("$.irDeadline").value("2025-04-30"));

		pay("2025-04-01").andExpect(status().isOk()).andExpect(jsonPath("$.amount").value("8979.00"));
		pay("2025-04-02").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Aucun salaire à payer pour 03/2025."));
		long slip = ((Number) slipOf(id).get("id")).longValue();
		List<Map<String, Object>> salary = jdbc.queryForList("""
				SELECT l.account_code, l.debit, l.credit FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE e.source_type = 'SALAIRE' AND e.source_id = ? ORDER BY l.position""", slip);
		assertThat(salary).extracting(l -> l.get("account_code")).containsExactly("4432", "5141");
		assertThat((BigDecimal) salary.get(1).get("credit")).isEqualByComparingTo("8979.00");

		remit("CNSS", "2025-04-08").andExpect(status().isOk()).andExpect(jsonPath("$.amount").value("2278.80"));
		remit("CNSS", "2025-04-09").andExpect(status().isConflict());
		remit("IR", "2025-04-20").andExpect(status().isOk()).andExpect(jsonPath("$.amount").value("514.80"));
		summary().andExpect(jsonPath("$.netToPay").value("0.00"))
			.andExpect(jsonPath("$.cnssPaidOn").value("2025-04-08"))
			.andExpect(jsonPath("$.irPaidOn").value("2025-04-20"));
		// Les dettes de paie de ce mois sont soldées : plus rien n'est dû à personne.
		assertThat(jdbc.queryForObject("""
				SELECT coalesce(sum(l.credit - l.debit), 0) FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE l.account_code IN ('4432', '4441', '4452') AND e.entry_date BETWEEN '2025-03-01' AND '2025-04-30'""",
				BigDecimal.class)).isEqualByComparingTo("0");

		// Un mois versé ne reçoit plus de bulletin.
		employee("Salarié Exemple Tardif", "5000", 0, "2020-01-15", true);
		run(LAST_MONTH).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Les charges de 03/2025 sont déjà versées : plus de nouveau bulletin pour ce mois."));
	}

	@Test
	void paymentDatesStayBetweenTheMonthAndToday() throws Exception {
		employee("Salarié Exemple Dates", "5000", 0, "2020-01-15", true);
		run(LAST_MONTH).andExpect(status().isOk());
		pay("2025-02-28").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("La date de paiement doit être entre le 01/03/2025 et aujourd'hui."));
		pay(java.time.LocalDate.now().plusDays(1).toString()).andExpect(status().isConflict());
	}

	private ResultActions summary() throws Exception {
		return mockMvc.perform(get("/api/payroll/summary").with(ADMIN).param("period", LAST_MONTH.toString()));
	}

	private ResultActions pay(String date) throws Exception {
		return mockMvc.perform(post("/api/payroll/pay").with(ADMIN).param("period", LAST_MONTH.toString()).param("date", date));
	}

	private ResultActions remit(String kind, String date) throws Exception {
		return mockMvc.perform(post("/api/payroll/remit").with(ADMIN).param("period", LAST_MONTH.toString()).param("kind", kind)
			.param("date", date));
	}

	@Test
	void variableItemsChangeTheGrossAndAreFrozenWithThePayslip() throws Exception {
		long id = employee("Salarié Exemple Variables", "10000", 2, "2020-01-15", true);
		ResultActions set = variables(id, """
				{"absenceDays":"2","overtimeHours":"10","bonus":"500"}""");
		set.andExpect(status().isOk()).andExpect(jsonPath("$.absenceDays").value("2")).andExpect(jsonPath("$.locked").value(false));
		run(LAST_MONTH).andExpect(status().isOk())
			.andExpect(jsonPath("$.payslips[?(@.employeeName == 'Salarié Exemple Variables')].gross").value("10385.22"))
			.andExpect(jsonPath("$.payslips[?(@.employeeName == 'Salarié Exemple Variables')].absenceDeduction").value("769.23"))
			.andExpect(jsonPath("$.payslips[?(@.employeeName == 'Salarié Exemple Variables')].overtimePay").value("654.45"))
			.andExpect(jsonPath("$.payslips[?(@.employeeName == 'Salarié Exemple Variables')].net").value("9271.45"));

		// Le bulletin est fait : ses éléments ne changent plus.
		variables(id, """
				{"absenceDays":"0","overtimeHours":"0","bonus":"0"}""").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Le bulletin de 03/2025 est déjà fait : ses éléments ne changent plus."));
		mockMvc.perform(get("/api/payroll/variables").with(ADMIN).param("period", LAST_MONTH.toString()))
			.andExpect(jsonPath("$[?(@.employeeName == 'Salarié Exemple Variables')].locked").value(true));

		long slip = ((Number) slipOf(id).get("id")).longValue();
		byte[] pdf = mockMvc.perform(get("/api/payroll/" + slip + "/pdf").with(ADMIN)).andReturn().getResponse().getContentAsByteArray();
		String text = new com.lowagie.text.pdf.parser.PdfTextExtractor(new com.lowagie.text.pdf.PdfReader(pdf)).getTextFromPage(1);
		assertThat(text).contains("Absences non payées (2 j)").contains("Heures supplémentaires (10 h)").contains("Prime")
			.contains("10385.22");
	}

	@Test
	void badVariableItemsAreRefused() throws Exception {
		long id = employee("Salarié Exemple Saisie", "5000", 0, "2020-01-15", true);
		variables(id, """
				{"absenceDays":"27","overtimeHours":"1.234","bonus":"-1"}""").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.absenceDays").value("Jours d'absence : 26 au plus."))
			.andExpect(jsonPath("$.overtimeHours").exists())
			.andExpect(jsonPath("$.bonus").value("Prime : 0 au moins."));
		mockMvc.perform(put("/api/payroll/variables/999999").with(ADMIN).param("period", LAST_MONTH.toString())
			.contentType(MediaType.APPLICATION_JSON).content("""
					{"absenceDays":"0","overtimeHours":"0","bonus":"0"}""")).andExpect(status().isNotFound());
	}

	private ResultActions variables(long employeeId, String json) throws Exception {
		return mockMvc.perform(put("/api/payroll/variables/" + employeeId).with(ADMIN).param("period", LAST_MONTH.toString())
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	@Test
	void thePayslipExistsAsPdf() throws Exception {
		long id = employee("Salarié Exemple PDF", "10000", 2, "2020-01-15", true);
		run(LAST_MONTH).andExpect(status().isOk());
		long slip = ((Number) slipOf(id).get("id")).longValue();
		byte[] pdf = mockMvc.perform(get("/api/payroll/" + slip + "/pdf").with(ADMIN))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		String text = new com.lowagie.text.pdf.parser.PdfTextExtractor(new com.lowagie.text.pdf.PdfReader(pdf)).getTextFromPage(1);
		assertThat(text).contains("BULLETIN DE PAIE").contains("Salarié Exemple PDF").contains("NET À PAYER").contains("8979.00")
			.contains("11772.60");
	}

	@Test
	void onlyActiveEmployeesAlreadyHiredArePaidAndNeverForTheFuture() throws Exception {
		long later = employee("Salarié Exemple Futur", "5000", 0, YearMonth.now().plusMonths(1).atDay(1).toString(), true);
		long gone = employee("Salarié Exemple Parti", "5000", 0, "2020-01-01", false);
		run(LAST_MONTH).andExpect(status().isOk());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM payslip WHERE employee_id IN (?, ?)", Integer.class, later, gone)).isZero();
		run(YearMonth.now().plusMonths(1)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("On ne paie pas un mois qui n'a pas commencé."));
	}

	@Test
	void aPayslipKeepsItsAmountsWhenTheEmployeeChanges() throws Exception {
		long id = employee("Salarié Exemple Deux", "4000", 0, "2021-03-01", true);
		run(LAST_MONTH).andExpect(status().isOk());
		mockMvc.perform(put("/api/employees/" + id).with(ADMIN).contentType(MediaType.APPLICATION_JSON).content("""
				{"name":"Salarié Exemple Deux","hiredOn":"2021-03-01","baseSalary":"4500","dependents":1,"active":true}"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.baseSalary").value("4500.00"));
		assertThat((BigDecimal) slipOf(id).get("gross")).isEqualByComparingTo("4000.00");
		mockMvc.perform(get("/api/payroll").with(ADMIN).param("period", LAST_MONTH.toString()))
			.andExpect(jsonPath("$[?(@.employeeName == 'Salarié Exemple Deux')].gross").value("4000.00"));
	}

	@Test
	void badEmployeesAreRefusedAndSalariesAreForAdminsOnly() throws Exception {
		employee("""
				{"name":"","hiredOn":"2021-03-01","baseSalary":"-1","dependents":13,"active":true}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.name").exists())
			.andExpect(jsonPath("$.baseSalary").exists())
			.andExpect(jsonPath("$.dependents").exists());
		RequestPostProcessor commercial = jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL"));
		mockMvc.perform(get("/api/employees").with(commercial)).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/payroll").with(commercial).param("period", LAST_MONTH.toString())).andExpect(status().isForbidden());
		mockMvc.perform(post("/api/payroll/runs").with(commercial).param("period", LAST_MONTH.toString()))
			.andExpect(status().isForbidden());
	}

}
