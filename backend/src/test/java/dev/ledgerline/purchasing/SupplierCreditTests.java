package dev.ledgerline.purchasing;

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

import dev.ledgerline.partner.Partner;
import dev.ledgerline.partner.PartnerRepository;
import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;
import dev.ledgerline.purchasing.PurchaseDtos.LineRequest;
import dev.ledgerline.purchasing.PurchaseDtos.PurchaseRequest;
import dev.ledgerline.purchasing.PurchaseDtos.SupplierInvoiceRequest;
import dev.ledgerline.stock.StockDtos.MoveRequest;
import dev.ledgerline.stock.StockMove;
import dev.ledgerline.stock.StockService;

// Vraie base locale ; @Transactional annule chaque test. Achat de 3 × 50 HT (TVA 20 %) = 180 TTC, reçu et facturé.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SupplierCreditTests {

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	private static final String TODAY = LocalDate.now().toString();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ProductRepository products;

	@Autowired
	private PartnerRepository partners;

	@Autowired
	private PurchaseService purchasing;

	@Autowired
	private StockService stock;

	@Autowired
	private JdbcTemplate jdbc;

	private Long invoiceId;

	private Product product;

	@BeforeEach
	void aSupplierInvoice() {
		Partner supplier = partners.save(new Partner(Partner.Type.SUPPLIER, "Fournisseur Avoir Test", null, null, null));
		Product p = new Product();
		p.setReference("AVF-TEST");
		p.setName("Produit avoir fournisseur");
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal("80.00"));
		p.setVatRate(new BigDecimal("20"));
		product = products.save(p);
		Long purchaseId = purchasing.create(new PurchaseRequest(supplier.getId(),
				List.of(new LineRequest(product.getId(), new BigDecimal("3"), new BigDecimal("50.00"))))).id();
		purchasing.send(purchaseId);
		purchasing.receive(purchaseId);
		invoiceId = purchasing.registerInvoice(purchaseId, new SupplierInvoiceRequest("FV-AVF-1", LocalDate.now(), null)).id();
	}

	private ResultActions credit(RequestPostProcessor who, String ref, String quantity) throws Exception {
		return mockMvc.perform(post("/api/supplier-invoices/" + invoiceId + "/credit-notes").with(who)
			.contentType(MediaType.APPLICATION_JSON).content("""
					{"supplierRef":"%s","issuedOn":"%s","reason":"Articles abîmés","lines":[{"position":1,"quantity":"%s"}]}"""
				.formatted(ref, TODAY, quantity)));
	}

	private ResultActions pay(String amount) throws Exception {
		return mockMvc.perform(post("/api/supplier-invoices/" + invoiceId + "/payments").with(ADMIN)
			.contentType(MediaType.APPLICATION_JSON).content("{\"amount\":\"" + amount + "\",\"method\":\"VIREMENT\"}"));
	}

	private BigDecimal available() {
		return jdbc.queryForObject("""
				SELECT coalesce(sum(CASE WHEN type = 'IN' THEN quantity ELSE -quantity END), 0) FROM stock_move WHERE product_id = ?""",
				BigDecimal.class, product.getId());
	}

	@Test
	void aReturnLowersTheStockTheDebtAndThePurchase() throws Exception {
		// 1 article retourné : 50 HT + 10 TVA = 60 TTC.
		credit(ADMIN, "AV-FRS-1", "1").andExpect(status().isCreated())
			.andExpect(jsonPath("$.credited").value("60.00"))
			.andExpect(jsonPath("$.remaining").value("120.00"))
			.andExpect(jsonPath("$.creditNotes[0].supplierRef").value("AV-FRS-1"))
			.andExpect(jsonPath("$.creditNotes[0].totalVat").value("10.00"))
			.andExpect(jsonPath("$.returnable[0].received").value("3"))
			.andExpect(jsonPath("$.returnable[0].returned").value("1"));
		assertThat(available()).isEqualByComparingTo("2");

		long id = jdbc.queryForObject("SELECT id FROM supplier_credit_note WHERE supplier_ref = 'AV-FRS-1'", Long.class);
		List<Map<String, Object>> lines = jdbc.queryForList("""
				SELECT l.account_code, l.debit, l.credit FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE e.source_type = 'AVOIR_FRS' AND e.source_id = ? ORDER BY l.position""", id);
		assertThat(lines).extracting(l -> l.get("account_code")).containsExactly("4411", "6111", "3455");
		assertThat((BigDecimal) lines.get(0).get("debit")).isEqualByComparingTo("60.00");
		assertThat((BigDecimal) lines.get(1).get("credit")).isEqualByComparingTo("50.00");
		assertThat((BigDecimal) lines.get(2).get("credit")).isEqualByComparingTo("10.00");
	}

	@Test
	void deductibleVatFollowsTheNetInvoice() throws Exception {
		credit(ADMIN, "AV-FRS-2", "1").andExpect(status().isCreated());
		BigDecimal before = deductibleToday();
		pay("120.00").andExpect(status().isCreated()).andExpect(jsonPath("$.remaining").value("0.00"))
			.andExpect(jsonPath("$.status").value("PAYEE"));
		// Payée en entier, nette des retours : on récupère la TVA des 2 articles gardés, 20,00 — pas les 30 de départ.
		assertThat(deductibleToday().subtract(before)).isEqualByComparingTo("20.00");
	}

	private BigDecimal deductibleToday() throws Exception {
		String body = mockMvc.perform(get("/api/vat").with(ADMIN).param("from", TODAY).param("to", TODAY))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return new BigDecimal(com.jayway.jsonpath.JsonPath.read(body, "$.totalDeductible").toString());
	}

	@Test
	void returnsStayWithinWhatWasReceivedAndWhatIsStillDue() throws Exception {
		credit(ADMIN, "AV-FRS-3", "4").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Ligne 1 (AVF-TEST) : 3 au plus peut encore être retourné."));
		credit(ADMIN, "AV-FRS-3", "2").andExpect(status().isCreated());
		credit(ADMIN, "AV-FRS-4", "2").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Ligne 1 (AVF-TEST) : 1 au plus peut encore être retourné."));
		credit(ADMIN, "AV-FRS-3", "1").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("L'avoir n° AV-FRS-3 est déjà saisi sur cette facture."));
		// Reste dû 60 : on en paie 30, il ne reste que 30 ; un avoir de 60 ne passe plus.
		pay("30.00").andExpect(status().isCreated());
		credit(ADMIN, "AV-FRS-5", "1").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("Avoir trop élevé : 60.00 TTC")));
	}

	@Test
	void aReturnNeedsTheGoodsInStock() throws Exception {
		stock.move(new MoveRequest(product.getId(), StockMove.Type.OUT, new BigDecimal("3"), "Vendu entre-temps"));
		credit(ADMIN, "AV-FRS-6", "1").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("Stock insuffisant pour AVF-TEST")));
	}

	@Test
	void creditNotesAreForTheWarehouseAndAdmins() throws Exception {
		credit(jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER")), "AV-FRS-7", "1").andExpect(status().isCreated());
		credit(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL")), "AV-FRS-8", "1").andExpect(status().isForbidden());
		mockMvc.perform(post("/api/supplier-invoices/" + invoiceId + "/credit-notes").with(ADMIN)
			.contentType(MediaType.APPLICATION_JSON).content("{\"supplierRef\":\"\",\"reason\":\"\",\"lines\":[]}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.supplierRef").exists())
			.andExpect(jsonPath("$.lines").exists());
	}

}
