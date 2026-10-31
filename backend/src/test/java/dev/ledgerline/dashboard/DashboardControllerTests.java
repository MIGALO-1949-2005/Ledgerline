package dev.ledgerline.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

import dev.ledgerline.invoicing.InvoiceDtos.PaymentRequest;
import dev.ledgerline.invoicing.InvoiceRepository;
import dev.ledgerline.invoicing.InvoiceService;
import dev.ledgerline.invoicing.Payment;
import dev.ledgerline.partner.Partner;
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

// La base locale contient déjà des données d'exemple : on compare donc AVANT / APRÈS (des écarts),
// jamais des totaux absolus. @Transactional annule tout à la fin.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DashboardControllerTests {

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SalesService sales;

	@Autowired
	private StockService stock;

	@Autowired
	private InvoiceService invoicing;

	@Autowired
	private SalesOrderRepository orders;

	@Autowired
	private InvoiceRepository invoices;

	@Autowired
	private ProductRepository products;

	@Autowired
	private PartnerRepository partners;

	@Autowired
	private JdbcTemplate jdbc;

	private Product product;

	private Partner client;

	@BeforeEach
	void data() {
		Product p = new Product();
		p.setReference("DASH-TEST");
		p.setName("Produit tableau de bord");
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal("10.00"));
		p.setVatRate(new BigDecimal("20"));
		product = products.save(p);
		client = partners.save(new Partner(Partner.Type.CLIENT, "Client Tableau Test", null, null, null));
		stock.move(new MoveRequest(product.getId(), StockMove.Type.IN, new BigDecimal("1000"), "Stock de test"));
	}

	// Devis → commande → facture pour `quantity` pièces à 10.00 HT. Renvoie l'id de la facture.
	private Long invoiced(String quantity) {
		Long quoteId = sales.createQuote(new QuoteRequest(client.getId(),
				List.of(new LineRequest(product.getId(), new BigDecimal(quantity))))).id();
		sales.send(quoteId);
		sales.accept(quoteId);
		sales.convertToOrder(quoteId);
		Long orderId = orders.findAll().stream().filter(o -> o.getQuote().getId().equals(quoteId)).findFirst().orElseThrow().getId();
		Long invoiceId = invoicing.invoiceOrder(orderId).summary().id();
		invoices.flush(); // le SQL du tableau de bord doit voir ce que JPA vient d'écrire
		return invoiceId;
	}

	private Map<String, Object> dashboard(YearMonth month) throws Exception {
		String body = mockMvc.perform(get("/api/dashboard").param("month", month.toString()).with(ADMIN))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		return JsonPath.parse(body).read("$");
	}

	private static BigDecimal amount(Map<String, Object> d, String field) {
		return new BigDecimal((String) d.get(field));
	}

	@Test
	void invoicesAndPaymentsMoveTheFigures() throws Exception {
		YearMonth now = YearMonth.now();
		Map<String, Object> before = dashboard(now);

		Long invoiceId = invoiced("3"); // 30.00 HT, 36.00 TTC
		invoicing.pay(invoiceId, new PaymentRequest(new BigDecimal("10.00"), null, Payment.Method.ESPECES, null, null));
		invoices.flush();
		Map<String, Object> after = dashboard(now);

		assertThat(amount(after, "revenueExclVat").subtract(amount(before, "revenueExclVat"))).isEqualByComparingTo("30.00");
		assertThat(amount(after, "collected").subtract(amount(before, "collected"))).isEqualByComparingTo("10.00");
		assertThat(amount(after, "outstanding").subtract(amount(before, "outstanding"))).isEqualByComparingTo("26.00");
		assertThat((int) after.get("orders") - (int) before.get("orders")).isEqualTo(1);
	}

	// Un mois lointain, sans aucune donnée d'exemple : là, on peut vérifier des valeurs EXACTES.
	private static final YearMonth EMPTY_MONTH = YearMonth.of(2001, 3);

	private void backdate(Long invoiceId, YearMonth month) {
		jdbc.update("update invoice set issued_on = ?, due_on = ? where id = ?",
				java.sql.Date.valueOf(month.atDay(1)), java.sql.Date.valueOf(month.atDay(1).plusDays(30)), invoiceId);
	}

	@Test
	void twelveMonthsWithoutHolesEndingWithTheChosenMonth() throws Exception {
		backdate(invoiced("5"), EMPTY_MONTH.minusMonths(3));

		List<Map<String, String>> months = JsonPath.read(dashboard(EMPTY_MONTH), "$.revenueByMonth");
		assertThat(months).hasSize(12);
		assertThat(months.get(0).get("month")).isEqualTo("2000-04");
		assertThat(months.get(11).get("month")).isEqualTo("2001-03");
		assertThat(months.get(8)).containsEntry("month", "2000-12").containsEntry("exclVat", "50.00");
		assertThat(months.get(11)).containsEntry("exclVat", "0.00");
	}

	@Test
	void eachMonthAlsoGivesInvoicedCollectedAndOutstandingAtMonthEnd() throws Exception {
		backdate(invoiced("5"), EMPTY_MONTH.minusMonths(3)); // 50.00 HT, 60.00 TTC, en décembre 2000

		List<Map<String, String>> months = JsonPath.read(dashboard(EMPTY_MONTH), "$.revenueByMonth");
		assertThat(months.get(7)).containsEntry("month", "2000-11").containsEntry("outstanding", "0.00");
		assertThat(months.get(8)).containsEntry("inclVat", "60.00").containsEntry("collected", "0.00")
			.containsEntry("outstanding", "60.00").containsEntry("margin", "0.00");
		// Rien payé ensuite : le reste à encaisser se reporte de mois en mois.
		assertThat(months.get(11)).containsEntry("inclVat", "0.00").containsEntry("outstanding", "60.00");
	}

	@Test
	void topProductsOfTheMonth() throws Exception {
		backdate(invoiced("2"), EMPTY_MONTH);
		backdate(invoiced("4"), EMPTY_MONTH);

		Map<String, Object> d = dashboard(EMPTY_MONTH);
		assertThat(d.get("revenueExclVat")).isEqualTo("60.00");
		List<Map<String, String>> top = JsonPath.read(d, "$.topProducts");
		assertThat(top).hasSize(1);
		assertThat(top.get(0)).containsEntry("reference", "DASH-TEST").containsEntry("quantity", "6").containsEntry("exclVat", "60.00");
	}

	@Test
	void aCreditNoteTakesTheRevenueBack() throws Exception {
		Long invoiceId = invoiced("5"); // 50.00 HT
		backdate(invoiceId, EMPTY_MONTH);
		invoicing.cancel(invoiceId, new dev.ledgerline.invoicing.InvoiceDtos.CancelRequest("Erreur de test"));
		invoices.flush();
		jdbc.update("update credit_note set issued_on = ? where invoice_id = ?", java.sql.Date.valueOf(EMPTY_MONTH.atDay(15)), invoiceId);

		Map<String, Object> d = dashboard(EMPTY_MONTH);
		assertThat(d.get("revenueExclVat")).isEqualTo("0.00"); // 50.00 facturés - 50.00 d'avoir
		assertThat((List<?>) JsonPath.read(d, "$.topProducts")).isEmpty(); // une facture annulée n'est pas une vente
	}

	@Test
	void onlyAdminAndCommercialSeeTheFigures() throws Exception {
		mockMvc.perform(get("/api/dashboard").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER"))))
			.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/dashboard").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL"))))
			.andExpect(status().isOk());
	}

}
