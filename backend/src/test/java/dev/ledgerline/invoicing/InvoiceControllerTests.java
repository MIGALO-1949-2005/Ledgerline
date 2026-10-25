package dev.ledgerline.invoicing;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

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

import dev.ledgerline.partner.Partner;
import jakarta.persistence.EntityManager;
import dev.ledgerline.partner.PartnerRepository;
import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;
import dev.ledgerline.sales.SalesDtos.LineRequest;
import dev.ledgerline.sales.SalesDtos.QuoteRequest;
import dev.ledgerline.sales.SalesOrderRepository;
import dev.ledgerline.sales.SalesService;
import dev.ledgerline.stock.StockDtos.MoveRequest;
import dev.ledgerline.stock.StockMove;
import dev.ledgerline.stock.StockService;

// Utilise la vraie base locale ; @Transactional annule chaque test, la base reste propre.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InvoiceControllerTests {

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SalesService sales;

	@Autowired
	private StockService stock;

	@Autowired
	private SalesOrderRepository orders;

	@Autowired
	private ProductRepository products;

	@Autowired
	private PartnerRepository partners;

	private Long orderId;

	@BeforeEach
	void anOrder() {
		Product p = new Product();
		p.setReference("INV-TEST");
		p.setName("Produit facture test");
		p.setUnit(Product.Unit.M2);
		p.setUnitPrice(new BigDecimal("85.00"));
		p.setVatRate(new BigDecimal("20"));
		p = products.save(p);
		Partner client = partners.save(new Partner(Partner.Type.CLIENT, "Client Facture Test", null, null, null));
		stock.move(new MoveRequest(p.getId(), StockMove.Type.IN, new BigDecimal("100"), "Stock de test"));
		Long quoteId = sales.createQuote(new QuoteRequest(client.getId(), List.of(new LineRequest(p.getId(), new BigDecimal("2.5"))))).id();
		sales.send(quoteId);
		sales.accept(quoteId);
		sales.convertToOrder(quoteId);
		orderId = orders.findAll().stream().filter(o -> o.getQuote().getId().equals(quoteId)).findFirst().orElseThrow().getId();
	}

	private ResultActions invoice(RequestPostProcessor who) throws Exception {
		return mockMvc.perform(post("/api/orders/" + orderId + "/invoice").with(who));
	}

	private Long invoiceId() throws Exception {
		String body = invoice(ADMIN).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.summary.id")).longValue();
	}

	private ResultActions pay(Long id, String json) throws Exception {
		return mockMvc.perform(post("/api/invoices/" + id + "/payments").with(ADMIN)
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	@Test
	void orderBecomesAnInvoiceWithTheSameTotal() throws Exception {
		invoice(ADMIN)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.summary.partnerName").value("Client Facture Test"))
			.andExpect(jsonPath("$.summary.status").value("NON_PAYEE"))
			.andExpect(jsonPath("$.summary.dueOn").value(LocalDate.now().plusDays(30).toString()))
			.andExpect(jsonPath("$.lines[0].totalExclVat").value("212.50"))
			.andExpect(jsonPath("$.vatByRate[0].rate").value("20"))
			.andExpect(jsonPath("$.vatByRate[0].vat").value("42.50"))
			.andExpect(jsonPath("$.summary.totalInclVat").value("255.00"));
	}

	@Test
	void anOrderIsInvoicedOnlyOnce() throws Exception {
		invoiceId();
		invoice(ADMIN).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("déjà facturée")));
		mockMvc.perform(post("/api/orders/999999/invoice").with(ADMIN)).andExpect(status().isNotFound());
	}

	@Test
	void paymentsUntilFullyPaid() throws Exception {
		Long id = invoiceId();
		pay(id, """
				{"amount":"100.00","method":"VIREMENT","reference":"VIR-001"}""")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.summary.status").value("PARTIELLE"))
			.andExpect(jsonPath("$.summary.remaining").value("155.00"));
		pay(id, """
				{"amount":"155.01","method":"CHEQUE"}""")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("il reste 155.00")));
		pay(id, """
				{"amount":"155","method":"CHEQUE"}""")
			.andExpect(jsonPath("$.summary.status").value("PAYEE"))
			.andExpect(jsonPath("$.summary.paid").value("255.00"))
			.andExpect(jsonPath("$.payments.length()").value(2))
			.andExpect(jsonPath("$.payments[1].amount").value("155.00"));
	}

	@Test
	void badPaymentsAreRejected() throws Exception {
		Long id = invoiceId();
		pay(id, """
				{"amount":"10.001","method":"CARTE"}""").andExpect(status().isBadRequest()).andExpect(jsonPath("$.amount").exists());
		pay(id, """
				{"amount":"10","method":"CARTE","paidOn":"%s"}""".formatted(LocalDate.now().plusDays(1)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.paidOn").exists());
		pay(id, """
				{"amount":"10","method":"CARTE","paidOn":"2000-01-01"}""").andExpect(status().isConflict());
		pay(id, """
				{"amount":"10"}""").andExpect(status().isBadRequest()).andExpect(jsonPath("$.method").exists());
	}

	@Test
	void magasinierCanReadButNotInvoiceOrCollect() throws Exception {
		RequestPostProcessor magasinier = jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER"));
		invoice(magasinier).andExpect(status().isForbidden());
		Long id = invoiceId();
		mockMvc.perform(get("/api/invoices").with(magasinier)).andExpect(status().isOk());
		mockMvc.perform(post("/api/invoices/" + id + "/payments").with(magasinier)
			.contentType(MediaType.APPLICATION_JSON).content("{\"amount\":\"1\",\"method\":\"CARTE\"}"))
			.andExpect(status().isForbidden());
	}

	@Test
	void invoiceDownloadsAsPdf() throws Exception {
		Long id = invoiceId();
		pay(id, """
				{"amount":"55","method":"ESPECES"}""").andExpect(status().isCreated());
		byte[] pdf = mockMvc.perform(get("/api/invoices/" + id + "/pdf").with(ADMIN))
			.andExpect(status().isOk())
			.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
				.contentType(MediaType.APPLICATION_PDF))
			.andReturn().getResponse().getContentAsByteArray();
		org.assertj.core.api.Assertions.assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
	}

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private InvoiceRepository invoices;

	// Place la facture 2 mois dans le passé : elle devient en retard.
	private void makeLate(Long invoiceId) {
		invoices.flush();
		jdbc.update("update invoice set issued_on = ?, due_on = ? where id = ?",
				java.sql.Date.valueOf(LocalDate.now().minusDays(60)), java.sql.Date.valueOf(LocalDate.now().minusDays(30)),
				invoiceId);
		entityManager.clear(); // relire la facture depuis la base, avec ses nouvelles dates
	}

	@Autowired
	private EntityManager entityManager;

	@Test
	void aCreditNoteCancelsTheInvoice() throws Exception {
		Long id = invoiceId();
		mockMvc.perform(post("/api/invoices/" + id + "/credit-note").with(ADMIN)
			.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Erreur de quantité\"}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.summary.status").value("ANNULEE"))
			.andExpect(jsonPath("$.summary.remaining").value("0.00"))
			.andExpect(jsonPath("$.creditNote.number").value(org.hamcrest.Matchers.startsWith("AV-")))
			.andExpect(jsonPath("$.creditNote.totalInclVat").value("255.00"));
		mockMvc.perform(get("/api/invoices/" + id + "/credit-note/pdf").with(ADMIN)).andExpect(status().isOk());
		pay(id, """
				{"amount":"1","method":"CARTE"}""").andExpect(status().isConflict());
		mockMvc.perform(post("/api/invoices/" + id + "/credit-note").with(ADMIN)
			.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\" \"}"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void lateInvoicesAreListedAndRemindedLevelByLevel() throws Exception {
		Long id = invoiceId();
		makeLate(id);

		mockMvc.perform(get("/api/reminders").with(ADMIN))
			.andExpect(jsonPath("$[?(@.invoiceId == %d)].daysLate".formatted(id)).value(30))
			.andExpect(jsonPath("$[?(@.invoiceId == %d)].nextReminder".formatted(id)).value("Rappel"));

		mockMvc.perform(post("/api/invoices/" + id + "/reminders").with(ADMIN))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.reminders[0].title").value("Rappel"));
		mockMvc.perform(get("/api/invoices/" + id + "/reminders/1/pdf").with(ADMIN)).andExpect(status().isOk());
		mockMvc.perform(get("/api/invoices/" + id + "/reminders/2/pdf").with(ADMIN)).andExpect(status().isNotFound());

		mockMvc.perform(get("/api/reminders").with(ADMIN))
			.andExpect(jsonPath("$[?(@.invoiceId == %d)].nextReminder".formatted(id)).value("Relance"));
	}

	@Test
	void anInvoiceOnTimeCannotBeReminded() throws Exception {
		Long id = invoiceId();
		mockMvc.perform(post("/api/invoices/" + id + "/reminders").with(ADMIN))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("pas en retard")));
	}

}
