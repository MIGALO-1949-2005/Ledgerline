package dev.ledgerline.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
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

import com.jayway.jsonpath.JsonPath;

// Vraie base locale ; @Transactional annule chaque test. Une paie de mars 2025 (aucune donnée d'exemple ce mois-là)
// et une facture fournisseur sont fabriquées ici ; les montants des autres données sont lus avant, puis comparés.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FinanceTests {

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbc;

	@BeforeEach
	void onlyTheEmployeesOfThisTest() {
		jdbc.update("UPDATE employee SET active = false");
	}

	private ResultActions finance(String month) throws Exception {
		return mockMvc.perform(get("/api/dashboard/finance").with(ADMIN).param("month", month));
	}

	private String read(ResultActions result, String path) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path).toString();
	}

	// Salarié à 10 000 DH, 2 personnes à charge : net 8 979, CNSS 2 278,80, IR 514,80, coût 11 772,60.
	private void march2025Payroll() throws Exception {
		mockMvc.perform(post("/api/employees").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content("""
				{"name":"Salarié Exemple Finances","hiredOn":"2020-01-15","baseSalary":"10000","dependents":2,"active":true}"""))
			.andExpect(status().isCreated());
		mockMvc.perform(post("/api/payroll/runs").with(ADMIN).param("period", "2025-03")).andExpect(status().isOk());
	}

	@Test
	void payrollDeadlinesAreLateAndDisappearOncePaid() throws Exception {
		BigDecimal debtsBefore = new BigDecimal(read(finance(LocalDate.now().toString().substring(0, 7)), "$.payrollDebts"));
		march2025Payroll();
		String month = LocalDate.now().toString().substring(0, 7);
		finance(month).andExpect(status().isOk())
			.andExpect(jsonPath("$.deadlines[?(@.label == 'Salaires 03/2025')].amount").value("8979.00"))
			.andExpect(jsonPath("$.deadlines[?(@.label == 'Salaires 03/2025')].late").value(true))
			.andExpect(jsonPath("$.deadlines[?(@.label == 'CNSS 03/2025')].dueOn").value("2025-04-10"))
			.andExpect(jsonPath("$.deadlines[?(@.label == 'CNSS 03/2025')].amount").value("2278.80"))
			.andExpect(jsonPath("$.deadlines[?(@.label == 'IR salaires 03/2025')].amount").value("514.80"));
		// Ce que l'entreprise doit pour la paie a augmenté de net + CNSS + IR.
		BigDecimal debtsAfter = new BigDecimal(read(finance(month), "$.payrollDebts"));
		assertThat(debtsAfter.subtract(debtsBefore)).isEqualByComparingTo("11772.60");

		BigDecimal bankBefore = new BigDecimal(read(finance(month), "$.bank"));
		mockMvc.perform(post("/api/payroll/pay").with(ADMIN).param("period", "2025-03").param("date", "2025-04-01"))
			.andExpect(status().isOk());
		finance(month).andExpect(jsonPath("$.deadlines[?(@.label == 'Salaires 03/2025')]").isEmpty())
			.andExpect(jsonPath("$.deadlines[?(@.label == 'CNSS 03/2025')]").isNotEmpty());
		assertThat(bankBefore.subtract(new BigDecimal(read(finance(month), "$.bank")))).isEqualByComparingTo("8979.00");
	}

	@Test
	void theResultOfAPastMonthComesFromTheIncomeStatement() throws Exception {
		march2025Payroll();
		// Mars 2025 n'a que cette paie : des charges, donc une perte du coût employeur.
		finance("2025-03").andExpect(jsonPath("$.at").value("2025-03-31"))
			.andExpect(jsonPath("$.monthResult").value("-11772.60"));
	}

	@Test
	void anUnpaidSupplierInvoiceIsADeadline() throws Exception {
		long supplier = jdbc.queryForObject("INSERT INTO partner (type, name) VALUES ('SUPPLIER', 'Fournisseur Exemple Échéance') RETURNING id",
				Long.class);
		long purchase = jdbc.queryForObject("INSERT INTO purchase_order (partner_id, status) VALUES (?, 'RECUE') RETURNING id",
				Long.class, supplier);
		LocalDate due = LocalDate.now().plusDays(5);
		long invoice = jdbc.queryForObject("""
				INSERT INTO supplier_invoice (purchase_order_id, partner_id, supplier_ref, issued_on, due_on, total_excl_vat,
				  total_vat, total_incl_vat) VALUES (?, ?, 'FF-ECHEANCE', ?, ?, 1000, 200, 1200) RETURNING id""", Long.class,
				purchase, supplier, due.minusDays(30), due);
		jdbc.update("INSERT INTO supplier_payment (supplier_invoice_id, amount, paid_on, method) VALUES (?, 200, ?, 'VIREMENT')",
				invoice, LocalDate.now());
		finance(LocalDate.now().toString().substring(0, 7))
			.andExpect(jsonPath("$.deadlines[?(@.label == 'Facture FF-ECHEANCE – Fournisseur Exemple Échéance')].amount").value("1000.00"))
			.andExpect(jsonPath("$.deadlines[?(@.label == 'Facture FF-ECHEANCE – Fournisseur Exemple Échéance')].late").value(false));
	}

	@Test
	void financesAreForAdminsOnly() throws Exception {
		RequestPostProcessor commercial = jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL"));
		mockMvc.perform(get("/api/dashboard/finance").with(commercial)).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/dashboard").with(commercial)).andExpect(status().isOk());
	}

}
