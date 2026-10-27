package dev.ledgerline.purchasing;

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

// Utilise la vraie base locale ; @Transactional annule chaque test.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SupplierInvoiceTests {

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	private static final LocalDate TODAY = LocalDate.now();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ProductRepository products;

	@Autowired
	private PartnerRepository partners;

	@Autowired
	private PurchaseService purchasing;

	private Partner supplier;

	private Product product;

	@BeforeEach
	void aSupplierAndAProduct() {
		supplier = partners.save(new Partner(Partner.Type.SUPPLIER, "Fournisseur FF Test", null, null, null));
		Product p = new Product();
		p.setReference("FF-TEST");
		p.setName("Produit facture fournisseur");
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal("80.00"));
		p.setVatRate(new BigDecimal("20"));
		product = products.save(p);
	}

	// Achat de 3 × 50 HT = 150 HT + 30 TVA = 180 TTC, réceptionné ou non.
	private Long purchase(boolean received) {
		Long id = purchasing.create(new PurchaseRequest(supplier.getId(),
				List.of(new LineRequest(product.getId(), new BigDecimal("3"), new BigDecimal("50.00"))))).id();
		purchasing.send(id);
		if (received) {
			purchasing.receive(id);
		}
		return id;
	}

	private ResultActions register(Long purchaseId, String json) throws Exception {
		return mockMvc.perform(post("/api/purchases/" + purchaseId + "/supplier-invoice").with(ADMIN)
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private String body(String ref, LocalDate issuedOn, LocalDate dueOn) {
		return "{\"supplierRef\":\"" + ref + "\",\"issuedOn\":\"" + issuedOn + "\""
				+ (dueOn == null ? "" : ",\"dueOn\":\"" + dueOn + "\"") + "}";
	}

	@Test
	void theSupplierInvoiceCopiesThePurchaseAndIsDueIn60DaysByDefault() throws Exception {
		Long id = purchase(true);
		register(id, body("FV-2026-001", TODAY, null))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.number").value(org.hamcrest.Matchers.startsWith("FF-")))
			.andExpect(jsonPath("$.supplierRef").value("FV-2026-001"))
			.andExpect(jsonPath("$.totalInclVat").value("180.00"))
			.andExpect(jsonPath("$.dueOn").value(TODAY.plusDays(60).toString()))
			.andExpect(jsonPath("$.overdue").value(false));
		mockMvc.perform(get("/api/purchases/" + id).with(ADMIN))
			.andExpect(jsonPath("$.supplierInvoice.supplierRef").value("FV-2026-001"));
		mockMvc.perform(get("/api/supplier-invoices").with(ADMIN))
			.andExpect(jsonPath("$.invoices[?(@.supplierRef == 'FV-2026-001')].supplierName").value("Fournisseur FF Test"));
	}

	@Test
	void theDueDateFollowsLaw69_21() throws Exception {
		register(purchase(true), body("FV-1", TODAY, TODAY.plusDays(120))).andExpect(status().isCreated());
		register(purchase(true), body("FV-2", TODAY, TODAY.plusDays(121))).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("69-21")));
		register(purchase(true), body("FV-3", TODAY, TODAY.minusDays(1))).andExpect(status().isConflict());
		register(purchase(true), body("FV-4", TODAY.plusDays(1), null)).andExpect(status().isBadRequest());
	}

	@Test
	void onlyAReceivedPurchaseIsInvoicedAndOnlyOnce() throws Exception {
		register(purchase(false), body("FV-10", TODAY, null)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("réceptionné")));
		Long id = purchase(true);
		register(id, body("FV-11", TODAY, null)).andExpect(status().isCreated());
		register(id, body("FV-12", TODAY, null)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("déjà saisie")));
	}

	@Test
	void theSameSupplierInvoiceCannotBeEnteredTwice() throws Exception {
		register(purchase(true), body("FV-20", TODAY, null)).andExpect(status().isCreated());
		register(purchase(true), body("fv-20", TODAY, null)).andExpect(status().isConflict()) // même numéro, casse différente
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("autre achat")));
	}

	@Test
	void aCommercialCannotEnterSupplierInvoices() throws Exception {
		mockMvc.perform(post("/api/purchases/" + purchase(true) + "/supplier-invoice")
			.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL")))
			.contentType(MediaType.APPLICATION_JSON).content(body("FV-30", TODAY, null)))
			.andExpect(status().isForbidden());
	}

}
