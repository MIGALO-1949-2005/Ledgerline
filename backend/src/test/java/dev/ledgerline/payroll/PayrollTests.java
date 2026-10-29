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

// Vraie base locale ; @Transactional annule chaque test. Salariés d'exemple uniquement. Mois payé : le mois dernier.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PayrollTests {

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	private static final YearMonth LAST_MONTH = YearMonth.now().minusMonths(1);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbc;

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
