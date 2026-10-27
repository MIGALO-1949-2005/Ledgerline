package dev.ledgerline.vat;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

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
import dev.ledgerline.partner.PartnerRepository;
import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;
import dev.ledgerline.purchasing.PurchaseDtos.PurchaseRequest;
import dev.ledgerline.purchasing.PurchaseDtos.SupplierInvoiceRequest;
import dev.ledgerline.purchasing.PurchaseDtos.SupplierPaymentRequest;
import dev.ledgerline.purchasing.SupplierPayment;
import dev.ledgerline.purchasing.PurchaseService;
import dev.ledgerline.sales.SalesDtos.LineRequest;
import dev.ledgerline.sales.SalesDtos.QuoteRequest;
import dev.ledgerline.sales.SalesOrderRepository;
import dev.ledgerline.sales.SalesService;
import dev.ledgerline.stock.StockDtos.MoveRequest;
import dev.ledgerline.stock.StockMove;
import dev.ledgerline.stock.StockService;
import jakarta.persistence.EntityManager;

// Utilise la vraie base locale ; @Transactional annule chaque test. Les paiements et réceptions sont placés
// dans une période lointaine (dans 2 ans) pour que les données d'exemple existantes ne s'y mélangent pas.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class VatControllerTests {

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	private static final LocalDate MONTH = LocalDate.now().plusYears(2).withDayOfMonth(1);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ProductRepository products;

	@Autowired
	private PartnerRepository partners;

	@Autowired
	private StockService stock;

	@Autowired
	private SalesService sales;

	@Autowired
	private SalesOrderRepository orders;

	@Autowired
	private PurchaseService purchasing;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private EntityManager entityManager;

	private ResultActions report() throws Exception {
		return mockMvc.perform(get("/api/vat").with(ADMIN)
			.param("from", MONTH.toString()).param("to", MONTH.plusMonths(1).minusDays(1).toString()));
	}

	private Product product(String vatRate) {
		Product p = new Product();
		p.setReference("TVA-TEST-" + vatRate);
		p.setName("Produit TVA " + vatRate);
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal("100.00"));
		p.setVatRate(new BigDecimal(vatRate));
		return products.save(p);
	}

	// Une facture de 100 HT à 20 % (TTC 120), dont 60 sont payés dans le mois testé.
	private void halfPaidInvoice() throws Exception {
		Product p = product("20");
		Partner client = partners.save(new Partner(Partner.Type.CLIENT, "Client TVA Test", null, null, null));
		stock.move(new MoveRequest(p.getId(), StockMove.Type.IN, BigDecimal.TEN, "Stock de test"));
		Long quoteId = sales.createQuote(new QuoteRequest(client.getId(), List.of(new LineRequest(p.getId(), BigDecimal.ONE)))).id();
		sales.send(quoteId);
		sales.accept(quoteId);
		sales.convertToOrder(quoteId);
		Long orderId = orders.findAll().stream().filter(o -> o.getQuote().getId().equals(quoteId)).findFirst().orElseThrow().getId();
		String body = mockMvc.perform(post("/api/orders/" + orderId + "/invoice").with(ADMIN))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		long invoiceId = ((Number) JsonPath.read(body, "$.summary.id")).longValue();
		mockMvc.perform(post("/api/invoices/" + invoiceId + "/payments").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
			.content("{\"amount\":\"60\",\"method\":\"VIREMENT\"}"))
			.andExpect(status().isCreated());
		// L'API refuse un paiement daté dans le futur : on le déplace directement en base.
		entityManager.flush();
		jdbc.update("update payment set paid_on = ? where invoice_id = ?", java.sql.Date.valueOf(MONTH.plusDays(9)), invoiceId);
		entityManager.clear();
	}

	// Un achat de 2 × 100 HT à 14 % (TVA 28) : reçu, facturé par le fournisseur, et PAYÉ dans le mois testé.
	private void paidPurchase() {
		Product p = product("14");
		Partner supplier = partners.save(new Partner(Partner.Type.SUPPLIER, "Fournisseur TVA Test", null, null, null));
		Long id = purchasing.create(new PurchaseRequest(supplier.getId(),
				List.of(new dev.ledgerline.purchasing.PurchaseDtos.LineRequest(p.getId(), new BigDecimal("2"), new BigDecimal("100.00"))))).id();
		purchasing.send(id);
		purchasing.receive(id);
		Long invoiceId = purchasing.registerInvoice(id, new SupplierInvoiceRequest("FV-TVA-1", LocalDate.now(), null)).id();
		purchasing.paySupplier(invoiceId, new SupplierPaymentRequest(new BigDecimal("228.00"), null, SupplierPayment.Method.VIREMENT, null));
		// L'API refuse un paiement daté dans le futur : on le déplace directement en base.
		entityManager.flush();
		jdbc.update("update supplier_payment set paid_on = ? where supplier_invoice_id = ?",
				java.sql.Date.valueOf(MONTH.plusDays(3)), invoiceId);
		entityManager.clear();
	}

	@Test
	void vatIsCollectedOnPaymentAndDeductedOnPurchases() throws Exception {
		halfPaidInvoice();
		paidPurchase();
		report()
			.andExpect(status().isOk())
			// La moitié de la facture est payée : la moitié de sa TVA (20 → 10) est due.
			.andExpect(jsonPath("$.collected[0].rate").value("20"))
			.andExpect(jsonPath("$.collected[0].base").value("50.00"))
			.andExpect(jsonPath("$.collected[0].vat").value("10.00"))
			.andExpect(jsonPath("$.deductible[0].rate").value("14"))
			.andExpect(jsonPath("$.deductible[0].vat").value("28.00"))
			// 10 collectés − 28 récupérables = crédit de 18, rien à payer ce mois-ci.
			.andExpect(jsonPath("$.toPay").value("0.00"))
			.andExpect(jsonPath("$.credit").value("18.00"));
	}

	@Test
	void aPurchaseNotYetPaidGivesNoVatBack() throws Exception {
		Product p = product("14");
		Partner supplier = partners.save(new Partner(Partner.Type.SUPPLIER, "Fournisseur TVA Test 2", null, null, null));
		Long id = purchasing.create(new PurchaseRequest(supplier.getId(),
				List.of(new dev.ledgerline.purchasing.PurchaseDtos.LineRequest(p.getId(), BigDecimal.ONE, new BigDecimal("100.00"))))).id();
		purchasing.send(id);
		purchasing.receive(id); // reçu, mais ni facturé ni payé
		mockMvc.perform(get("/api/vat").with(ADMIN).param("from", LocalDate.now().toString()).param("to", LocalDate.now().toString()))
			.andExpect(jsonPath("$.deductible[?(@.rate == '14')]").isEmpty());
	}

	@Test
	void anEmptyPeriodOwesNothing() throws Exception {
		report()
			.andExpect(jsonPath("$.collected.length()").value(0))
			.andExpect(jsonPath("$.totalCollected").value("0.00"))
			.andExpect(jsonPath("$.toPay").value("0.00"));
	}

	@Test
	void onlyMoroccanRatesAreAcceptedOnProducts() throws Exception {
		mockMvc.perform(post("/api/products").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content("""
				{"reference":"TVA-55","name":"Taux français","unit":"PIECE","unitPrice":"10.00","vatRate":"5.5"}"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(MoroccanVat.MESSAGE));
		mockMvc.perform(post("/api/products").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content("""
				{"reference":"TVA-14","name":"Taux réduit","unit":"PIECE","unitPrice":"10.00","vatRate":"14"}"""))
			.andExpect(status().isCreated());
	}

	@Test
	void theReportIsForAdminsAndForASensiblePeriod() throws Exception {
		mockMvc.perform(get("/api/vat").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL")))
			.param("from", "2026-10-01").param("to", "2026-10-31"))
			.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/vat").with(ADMIN).param("from", "2026-10-31").param("to", "2026-10-01"))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/vat").with(ADMIN).param("from", "2026-01-01").param("to", "2028-01-01"))
			.andExpect(status().isBadRequest());
	}

}
