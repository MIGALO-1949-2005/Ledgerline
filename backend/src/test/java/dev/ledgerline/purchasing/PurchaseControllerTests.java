package dev.ledgerline.purchasing;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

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

import com.jayway.jsonpath.JsonPath;

import dev.ledgerline.partner.Partner;
import dev.ledgerline.partner.PartnerRepository;
import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;

// Utilise la vraie base locale ; @Transactional annule chaque test, la base reste propre.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PurchaseControllerTests {

	private static final RequestPostProcessor MAGASINIER = jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ProductRepository products;

	@Autowired
	private PartnerRepository partners;

	private Product product;

	private Partner supplier;

	private Partner client;

	@BeforeEach
	void data() {
		Product p = new Product();
		p.setReference("ACH-TEST");
		p.setName("Produit achat test");
		p.setUnit(Product.Unit.M2);
		p.setUnitPrice(new BigDecimal("85.00"));
		p.setVatRate(new BigDecimal("20"));
		product = products.save(p);
		supplier = partners.save(new Partner(Partner.Type.SUPPLIER, "Fournisseur Achat Test", null, null, null));
		client = partners.save(new Partner(Partner.Type.CLIENT, "Client Achat Test", null, null, null));
	}

	private ResultActions postAs(RequestPostProcessor who, String url, String json) throws Exception {
		return mockMvc.perform(post(url).with(who).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private String body(Long partnerId, String quantity, String unitCost) {
		return """
				{"supplierId":%d,"lines":[{"productId":%d,"quantity":"%s","unitCost":"%s"}]}"""
			.formatted(partnerId, product.getId(), quantity, unitCost);
	}

	private Long createPurchase() throws Exception {
		String json = postAs(MAGASINIER, "/api/purchases", body(supplier.getId(), "40", "52.5"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("BROUILLON"))
			.andExpect(jsonPath("$.lines[0].unitCost").value("52.50"))
			.andExpect(jsonPath("$.totalExclVat").value("2100.00"))
			.andExpect(jsonPath("$.totalInclVat").value("2520.00"))
			.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(json, "$.id")).longValue();
	}

	private ResultActions stockLevel() throws Exception {
		return mockMvc.perform(get("/api/stock").with(MAGASINIER));
	}

	@Test
	void receivingAPurchaseBringsStockIn() throws Exception {
		Long id = createPurchase();
		String url = "/api/purchases/" + id;
		String level = "$[?(@.reference == 'ACH-TEST')].available";

		postAs(MAGASINIER, url + "/send", "").andExpect(jsonPath("$.status").value("ENVOYEE"));
		stockLevel().andExpect(jsonPath(level).value("0")); // envoyé ≠ reçu : rien n'est encore entré

		postAs(MAGASINIER, url + "/receive", "")
			.andExpect(jsonPath("$.status").value("RECUE"))
			.andExpect(jsonPath("$.receivedAt").isString());
		stockLevel().andExpect(jsonPath(level).value("40"));
		mockMvc.perform(get("/api/stock/" + product.getId() + "/moves").with(MAGASINIER))
			.andExpect(jsonPath("$[0].reason").value(org.hamcrest.Matchers.startsWith("Réception ACH-")));
	}

	@Test
	void aPurchaseIsReceivedOnlyOnceAndNeverBeforeBeingSent() throws Exception {
		Long id = createPurchase();
		String url = "/api/purchases/" + id;

		postAs(MAGASINIER, url + "/receive", "")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Impossible de passer l'achat de BROUILLON à RECUE."));
		postAs(MAGASINIER, url + "/send", "").andExpect(status().isOk());
		postAs(MAGASINIER, url + "/receive", "").andExpect(status().isOk());
		postAs(MAGASINIER, url + "/receive", "").andExpect(status().isConflict());
		stockLevel().andExpect(jsonPath("$[?(@.reference == 'ACH-TEST')].available").value("40"));
	}

	@Test
	void badPurchasesAreRejected() throws Exception {
		postAs(MAGASINIER, "/api/purchases", body(client.getId(), "1", "1"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("Un achat se fait auprès d'un fournisseur, pas d'un client."));
		postAs(MAGASINIER, "/api/purchases", body(supplier.getId(), "1", "-1"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$['lines[0].unitCost']").exists());
		postAs(MAGASINIER, "/api/purchases", """
				{"supplierId":%d,"lines":[]}""".formatted(supplier.getId()))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/purchases/999999").with(MAGASINIER)).andExpect(status().isNotFound());
	}

	@Test
	void commercialNeitherReadsNorBuys() throws Exception {
		RequestPostProcessor commercial = jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL"));
		postAs(commercial, "/api/purchases", body(supplier.getId(), "1", "1")).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/purchases").with(commercial)).andExpect(status().isForbidden());
	}

}
