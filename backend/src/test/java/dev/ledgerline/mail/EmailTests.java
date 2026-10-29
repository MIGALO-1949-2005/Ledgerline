package dev.ledgerline.mail;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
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

import com.jayway.jsonpath.JsonPath;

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

// Pas de serveur SMTP en test (ni sur le PC) : chaque envoi est « simulé », mais il est noté au journal.
// Vraie base locale ; @Transactional annule chaque test.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class EmailTests {

	static final RequestPostProcessor ADMIN = jwt().jwt(j -> j.subject("admin.mail@ledgerline.example"))
		.authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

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

	private Product product;

	@BeforeEach
	void aProduct() {
		Product p = new Product();
		p.setReference("MAIL-TEST");
		p.setName("Produit e-mail test");
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal("100.00"));
		p.setVatRate(new BigDecimal("20"));
		product = products.save(p);
		stock.move(new MoveRequest(product.getId(), StockMove.Type.IN, BigDecimal.TEN, "Stock de test"));
	}

	private long quote(String clientEmail) {
		Partner client = partners.save(new Partner(Partner.Type.CLIENT, "Client E-mail Test", null, null, clientEmail));
		return sales.createQuote(new QuoteRequest(client.getId(), List.of(new LineRequest(product.getId(), BigDecimal.ONE)))).id();
	}

	// Facture de 120 TTC pour un client qui a l'e-mail donné.
	private long invoice(String clientEmail) throws Exception {
		long quoteId = quote(clientEmail);
		sales.send(quoteId);
		sales.accept(quoteId);
		sales.convertToOrder(quoteId);
		Long orderId = orders.findAll().stream().filter(o -> o.getQuote().getId().equals(quoteId)).findFirst().orElseThrow().getId();
		String body = mockMvc.perform(post("/api/orders/" + orderId + "/invoice").with(ADMIN))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.summary.id")).longValue();
	}

	static ResultActions send(MockMvc mockMvc, RequestPostProcessor who, String url, String to) throws Exception {
		return mockMvc.perform(post(url).with(who).contentType(MediaType.APPLICATION_JSON)
			.content(to == null ? "{}" : "{\"to\":\"" + to + "\"}"));
	}

	@Test
	void anInvoiceGoesToTheClientByDefaultAndIsLogged() throws Exception {
		long id = invoice("client.mail@exemple.test");
		send(mockMvc, ADMIN, "/api/invoices/" + id + "/email", null).andExpect(status().isOk())
			.andExpect(jsonPath("$.recipient").value("client.mail@exemple.test"))
			.andExpect(jsonPath("$.status").value("SIMULE"))
			.andExpect(jsonPath("$.sentBy").value("admin.mail@ledgerline.example"))
			.andExpect(jsonPath("$.document").value(org.hamcrest.Matchers.startsWith("FAC-")))
			.andExpect(jsonPath("$.subject").value(org.hamcrest.Matchers.startsWith("Facture FAC-")));
		mockMvc.perform(get("/api/emails").with(ADMIN))
			.andExpect(jsonPath("$[0].recipient").value("client.mail@exemple.test"));
	}

	@Test
	void aQuoteCanGoToAnotherAddress() throws Exception {
		long id = quote("client.mail@exemple.test");
		send(mockMvc, ADMIN, "/api/quotes/" + id + "/email", " achats@exemple.test ").andExpect(status().isOk())
			.andExpect(jsonPath("$.recipient").value("achats@exemple.test"))
			.andExpect(jsonPath("$.subject").value(org.hamcrest.Matchers.startsWith("Devis DEV-")));
	}

	@Test
	void badOrMissingAddressesAreRefused() throws Exception {
		long id = invoice(null);
		send(mockMvc, ADMIN, "/api/invoices/" + id + "/email", null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Pas d'adresse e-mail : le client n'en a pas, saisis-en une."));
		send(mockMvc, ADMIN, "/api/invoices/" + id + "/email", "pas-une-adresse").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Adresse e-mail invalide : pas-une-adresse."));
		// Relance jamais envoyée : rien à joindre.
		send(mockMvc, ADMIN, "/api/invoices/" + id + "/reminders/1/email", "client@exemple.test").andExpect(status().isNotFound());
	}

	@Test
	void sendingIsForSalesPeopleAndTheLogForAdmins() throws Exception {
		long id = invoice("client.mail@exemple.test");
		send(mockMvc, jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL")), "/api/invoices/" + id + "/email", null)
			.andExpect(status().isOk());
		send(mockMvc, jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER")), "/api/invoices/" + id + "/email", null)
			.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/emails").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL"))))
			.andExpect(status().isForbidden());
	}

}
