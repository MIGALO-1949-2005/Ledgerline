package dev.ledgerline.sales;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.assertj.core.api.Assertions;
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
import dev.ledgerline.stock.StockMove;
import dev.ledgerline.stock.StockMoveRepository;

// Utilise la vraie base locale ; @Transactional annule chaque test, la base reste propre.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SalesControllerTests {

	private static final RequestPostProcessor COMMERCIAL = jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ProductRepository products;

	@Autowired
	private PartnerRepository partners;

	@Autowired
	private StockMoveRepository moves;

	private Product sheet;

	private Product screw;

	private Partner client;

	@BeforeEach
	void data() {
		sheet = products.save(product("SAL-TOLE", "M2", "85.00"));
		screw = products.save(product("SAL-VIS", "PIECE", "0.35"));
		client = partners.save(new Partner(Partner.Type.CLIENT, "Client Ventes Test", null, null, null));
		// Assez de stock pour que les commandes de ces tests passent (une commande fait baisser le stock).
		moves.save(new StockMove(sheet, StockMove.Type.IN, new BigDecimal("100"), "Stock de test", null));
		moves.save(new StockMove(screw, StockMove.Type.IN, new BigDecimal("1000"), "Stock de test", null));
	}

	private static Product product(String reference, String unit, String price) {
		Product p = new Product();
		p.setReference(reference);
		p.setName("Produit " + reference);
		p.setUnit(Product.Unit.valueOf(unit));
		p.setUnitPrice(new BigDecimal(price));
		p.setVatRate(new BigDecimal("20"));
		return p;
	}

	private ResultActions postAs(RequestPostProcessor who, String url, String json) throws Exception {
		return mockMvc.perform(post(url).with(who).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private Long createQuote() throws Exception {
		String body = postAs(COMMERCIAL, "/api/quotes", """
				{"partnerId":%d,"lines":[{"productId":%d,"quantity":"2.5"},{"productId":%d,"quantity":"3"}]}"""
			.formatted(client.getId(), sheet.getId(), screw.getId()))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.id")).longValue();
	}

	@Test
	void quoteGoesThroughEveryStateUntilItBecomesAnOrder() throws Exception {
		Long id = createQuote();
		String url = "/api/quotes/" + id;

		mockMvc.perform(get(url).with(COMMERCIAL))
			.andExpect(jsonPath("$.status").value("BROUILLON"))
			.andExpect(jsonPath("$.lines.length()").value(2))
			.andExpect(jsonPath("$.lines[0].totalExclVat").value("212.50"))
			.andExpect(jsonPath("$.totalExclVat").value("213.55"))
			.andExpect(jsonPath("$.totalVat").value("42.71"))
			.andExpect(jsonPath("$.totalInclVat").value("256.26"));

		postAs(COMMERCIAL, url + "/send", "").andExpect(jsonPath("$.status").value("ENVOYE"));
		postAs(COMMERCIAL, url + "/accept", "").andExpect(jsonPath("$.status").value("ACCEPTE"));
		postAs(COMMERCIAL, url + "/order", "")
			.andExpect(jsonPath("$.status").value("COMMANDE"))
			.andExpect(jsonPath("$.orderNumber").isString());

		mockMvc.perform(get("/api/orders").with(COMMERCIAL))
			.andExpect(jsonPath("$[0].quoteId").value(id))
			.andExpect(jsonPath("$[0].totalInclVat").value("256.26"));
	}

	@Test
	void statesCannotBeSkippedOrRepeated() throws Exception {
		Long id = createQuote();
		String url = "/api/quotes/" + id;

		postAs(COMMERCIAL, url + "/order", "")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Impossible de passer le devis de BROUILLON à COMMANDE."));

		postAs(COMMERCIAL, url + "/send", "").andExpect(status().isOk());
		postAs(COMMERCIAL, url + "/accept", "").andExpect(status().isOk());
		postAs(COMMERCIAL, url + "/order", "").andExpect(status().isOk());
		postAs(COMMERCIAL, url + "/order", "").andExpect(status().isConflict());
	}

	@Test
	void quoteKeepsThePriceItWasMadeWith() throws Exception {
		Long id = createQuote();
		sheet.setUnitPrice(new BigDecimal("999.00"));
		products.saveAndFlush(sheet);

		mockMvc.perform(get("/api/quotes/" + id).with(COMMERCIAL))
			.andExpect(jsonPath("$.lines[0].unitPrice").value("85.00"))
			.andExpect(jsonPath("$.totalInclVat").value("256.26"));
	}

	@Test
	void badQuotesAreRejected() throws Exception {
		Partner supplier = partners.save(new Partner(Partner.Type.SUPPLIER, "Fournisseur Ventes Test", null, null, null));

		postAs(COMMERCIAL, "/api/quotes", """
				{"partnerId":%d,"lines":[{"productId":%d,"quantity":"1"}]}""".formatted(supplier.getId(), sheet.getId()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("Un devis se fait pour un client, pas un fournisseur."));
		postAs(COMMERCIAL, "/api/quotes", """
				{"partnerId":%d,"lines":[]}""".formatted(client.getId()))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.lines").value("Ajoute au moins une ligne."));
		postAs(COMMERCIAL, "/api/quotes", """
				{"partnerId":%d,"lines":[{"productId":%d,"quantity":"-1"}]}""".formatted(client.getId(), sheet.getId()))
			.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/quotes/999999").with(COMMERCIAL)).andExpect(status().isNotFound());
	}

	@Test
	void magasinierCannotMakeQuotes() throws Exception {
		RequestPostProcessor magasinier = jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER"));
		postAs(magasinier, "/api/quotes", """
				{"partnerId":%d,"lines":[{"productId":%d,"quantity":"1"}]}""".formatted(client.getId(), sheet.getId()))
			.andExpect(status().isForbidden());
	}

	@Test
	void quoteDownloadsAsPdf() throws Exception {
		Long id = createQuote();
		byte[] pdf = mockMvc.perform(get("/api/quotes/" + id + "/pdf").with(COMMERCIAL))
			.andExpect(status().isOk())
			.andExpect(content().contentType(MediaType.APPLICATION_PDF))
			.andReturn().getResponse().getContentAsByteArray();
		Assertions.assertThat(new String(pdf, 0, 5)).isEqualTo("%PDF-");
	}

	@Test
	void aDraftQuoteCanBeRewrittenButNotOnceSent() throws Exception {
		Long id = createQuote();
		String url = "/api/quotes/" + id;
		String newLines = """
				{"partnerId":%d,"lines":[{"productId":%d,"quantity":"10"}]}""".formatted(client.getId(), screw.getId());

		mockMvc.perform(put(url).with(COMMERCIAL).contentType(MediaType.APPLICATION_JSON).content(newLines))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.lines.length()").value(1))
			.andExpect(jsonPath("$.lines[0].position").value(1))
			.andExpect(jsonPath("$.totalInclVat").value("4.20"));

		postAs(COMMERCIAL, url + "/send", "").andExpect(status().isOk());
		mockMvc.perform(put(url).with(COMMERCIAL).contentType(MediaType.APPLICATION_JSON).content(newLines))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Seul un devis en brouillon peut être modifié (celui-ci est ENVOYE)."));
		mockMvc.perform(put(url).with(jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER")))
			.contentType(MediaType.APPLICATION_JSON).content(newLines))
			.andExpect(status().isForbidden());
	}

	@Test
	void unknownWriteRoutesAreClosedByDefault() throws Exception {
		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/quotes/1")
			.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
			.andExpect(status().isForbidden());
	}

}
