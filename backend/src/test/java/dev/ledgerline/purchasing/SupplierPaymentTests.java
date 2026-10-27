package dev.ledgerline.purchasing;

import static org.hamcrest.Matchers.contains;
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
import dev.ledgerline.purchasing.PurchaseDtos.SupplierInvoiceRequest;

// Utilise la vraie base locale ; @Transactional annule chaque test.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SupplierPaymentTests {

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

	private Long invoiceId;

	// Facture fournisseur FV-PAY-1 : 3 × 50 HT = 150 HT + 30 TVA = 180 TTC, reçue aujourd'hui.
	@BeforeEach
	void aSupplierInvoice() {
		Partner supplier = partners.save(new Partner(Partner.Type.SUPPLIER, "Fournisseur Paiement Test", null, null, null));
		Product p = new Product();
		p.setReference("PAY-TEST");
		p.setName("Produit paiement fournisseur");
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal("80.00"));
		p.setVatRate(new BigDecimal("20"));
		p = products.save(p);
		Long purchaseId = purchasing.create(new PurchaseRequest(supplier.getId(),
				List.of(new LineRequest(p.getId(), new BigDecimal("3"), new BigDecimal("50.00"))))).id();
		purchasing.send(purchaseId);
		purchasing.receive(purchaseId);
		invoiceId = purchasing.registerInvoice(purchaseId, new SupplierInvoiceRequest("FV-PAY-1", LocalDate.now(), null)).id();
	}

	private ResultActions pay(String json) throws Exception {
		return mockMvc.perform(post("/api/supplier-invoices/" + invoiceId + "/payments").with(ADMIN)
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private ResultActions journal() throws Exception {
		return mockMvc.perform(get("/api/accounting/journal").with(ADMIN).param("from", TODAY).param("to", TODAY));
	}

	@Test
	void aSupplierInvoiceIsPaidInSeveralTimes() throws Exception {
		pay("{\"amount\":\"100\",\"method\":\"VIREMENT\",\"reference\":\"VIR-FRS-1\"}")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("PARTIELLE"))
			.andExpect(jsonPath("$.paid").value("100.00"))
			.andExpect(jsonPath("$.remaining").value("80.00"));
		pay("{\"amount\":\"80\",\"method\":\"ESPECES\"}")
			.andExpect(jsonPath("$.status").value("PAYEE"))
			.andExpect(jsonPath("$.payments.length()").value(2));
	}

	@Test
	void neverPayMoreThanWhatIsLeftNorBeforeTheInvoice() throws Exception {
		pay("{\"amount\":\"180.01\",\"method\":\"VIREMENT\"}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Paiement trop élevé : il reste 180.00 à payer sur la facture FV-PAY-1."));
		pay("{\"amount\":\"10\",\"method\":\"VIREMENT\",\"paidOn\":\"" + LocalDate.now().minusDays(1) + "\"}")
			.andExpect(status().isConflict());
		pay("{\"amount\":\"10\",\"method\":\"LCN\"}").andExpect(status().isBadRequest()); // pas un mode accepté ici
	}

	@Test
	void eachPaymentIsBookedAgainstTheSupplierDebt() throws Exception {
		pay("{\"amount\":\"100\",\"method\":\"VIREMENT\",\"reference\":\"VIR-FRS-2\"}").andExpect(status().isCreated());
		pay("{\"amount\":\"80\",\"method\":\"ESPECES\"}").andExpect(status().isCreated());
		journal()
			.andExpect(jsonPath("$[?(@.label =~ /Règlement fournisseur FV-PAY-1.*VIREMENT.*/)].journal", contains("BQ")))
			.andExpect(jsonPath("$[?(@.label =~ /Règlement fournisseur FV-PAY-1.*VIREMENT.*/)].lines[*].accountCode", contains("4411", "5141")))
			.andExpect(jsonPath("$[?(@.label =~ /Règlement fournisseur FV-PAY-1.*ESPECES.*/)].journal", contains("CA")))
			.andExpect(jsonPath("$[?(@.label =~ /Règlement fournisseur FV-PAY-1.*ESPECES.*/)].lines[*].accountCode", contains("4411", "5161")));
	}

	@Test
	void theLedgerSaysWhatIsLeftToPay() throws Exception {
		pay("{\"amount\":\"30\",\"method\":\"VIREMENT\"}").andExpect(status().isCreated());
		mockMvc.perform(get("/api/supplier-invoices").with(ADMIN))
			.andExpect(jsonPath("$.invoices[?(@.supplierRef == 'FV-PAY-1')].remaining", contains("150.00")))
			.andExpect(jsonPath("$.totalToPay").isString());
	}

	@Test
	void onlyTheAdminPaysSuppliers() throws Exception {
		mockMvc.perform(post("/api/supplier-invoices/" + invoiceId + "/payments")
			.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER")))
			.contentType(MediaType.APPLICATION_JSON).content("{\"amount\":\"10\",\"method\":\"VIREMENT\"}"))
			.andExpect(status().isForbidden());
	}

}
