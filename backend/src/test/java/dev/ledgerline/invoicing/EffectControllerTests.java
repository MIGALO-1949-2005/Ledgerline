package dev.ledgerline.invoicing;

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

// Utilise la vraie base locale ; @Transactional annule chaque test.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class EffectControllerTests {

	private static final RequestPostProcessor COMMERCIAL =
			jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL"));

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	private static final String TODAY = LocalDate.now().toString();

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

	private long invoiceId;

	// Facture de 100 HT + 20 % = 120 TTC pour « Client Effet Test ».
	@BeforeEach
	void anInvoice() throws Exception {
		Product p = new Product();
		p.setReference("EFFET-TEST");
		p.setName("Produit effet test");
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal("100.00"));
		p.setVatRate(new BigDecimal("20"));
		p = products.save(p);
		stock.move(new MoveRequest(p.getId(), StockMove.Type.IN, BigDecimal.TEN, "Stock de test"));
		Partner client = partners.save(new Partner(Partner.Type.CLIENT, "Client Effet Test", null, null, null));
		Long quoteId = sales.createQuote(new QuoteRequest(client.getId(), List.of(new LineRequest(p.getId(), BigDecimal.ONE)))).id();
		sales.send(quoteId);
		sales.accept(quoteId);
		sales.convertToOrder(quoteId);
		Long orderId = orders.findAll().stream().filter(o -> o.getQuote().getId().equals(quoteId)).findFirst().orElseThrow().getId();
		String body = mockMvc.perform(post("/api/orders/" + orderId + "/invoice").with(ADMIN))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		invoiceId = ((Number) JsonPath.read(body, "$.summary.id")).longValue();
	}

	private long pay(String json) throws Exception {
		String body = mockMvc.perform(post("/api/invoices/" + invoiceId + "/payments").with(COMMERCIAL)
			.contentType(MediaType.APPLICATION_JSON).content(json))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.payments[-1].id")).longValue();
	}

	private ResultActions action(long paymentId, String action) throws Exception {
		return mockMvc.perform(post("/api/effects/" + paymentId + "/" + action).with(COMMERCIAL));
	}

	private ResultActions journal() throws Exception {
		return mockMvc.perform(get("/api/accounting/journal").with(ADMIN).param("from", TODAY).param("to", TODAY));
	}

	@Test
	void aChequeWaitsInTheDrawerThenGoesToTheBank() throws Exception {
		long id = pay("{\"amount\":\"120\",\"method\":\"CHEQUE\",\"reference\":\"CHQ-EFFET-1\"}");
		mockMvc.perform(get("/api/effects").with(COMMERCIAL))
			.andExpect(jsonPath("$.effects[?(@.paymentId == " + id + ")].status", contains("EN_PORTEFEUILLE")))
			.andExpect(jsonPath("$.effects[?(@.paymentId == " + id + ")].due", contains(true))); // payable à vue
		journal().andExpect(jsonPath("$[?(@.label =~ /.*CHQ-EFFET-1.*/)].lines[*].accountCode", contains("5111", "3421")));

		action(id, "clear").andExpect(status().isConflict()); // il faut d'abord le remettre à la banque
		action(id, "deposit").andExpect(jsonPath("$.status").value("REMIS"));
		action(id, "clear").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ENCAISSE"));
		journal().andExpect(jsonPath("$[?(@.label =~ /Encaissement CHEQUE CHQ-EFFET-1.*/)].lines[*].accountCode",
				contains("5141", "5111")));
	}

	@Test
	void aBouncedLcnMakesTheInvoiceDueAgain() throws Exception {
		long id = pay("{\"amount\":\"120\",\"method\":\"LCN\",\"reference\":\"LCN-EFFET-1\",\"dueOn\":\"" + TODAY + "\"}");
		mockMvc.perform(get("/api/invoices/" + invoiceId).with(ADMIN)).andExpect(jsonPath("$.summary.status").value("PAYEE"));

		action(id, "deposit").andExpect(status().isOk());
		action(id, "bounce").andExpect(jsonPath("$.status").value("IMPAYE"));
		mockMvc.perform(get("/api/invoices/" + invoiceId).with(ADMIN))
			.andExpect(jsonPath("$.summary.status").value("NON_PAYEE"))
			.andExpect(jsonPath("$.summary.remaining").value("120.00"));
		journal()
			.andExpect(jsonPath("$[?(@.label =~ /Règlement .*LCN-EFFET-1.*/)].lines[*].accountCode", contains("3425", "3421")))
			.andExpect(jsonPath("$[?(@.label =~ /Impayé LCN LCN-EFFET-1.*/)].lines[*].accountCode", contains("3421", "3425")));
	}

	@Test
	void anLcnIsNotCashedBeforeItsDueDate() throws Exception {
		String inTwoMonths = LocalDate.now().plusMonths(2).toString();
		long id = pay("{\"amount\":\"120\",\"method\":\"LCN\",\"reference\":\"LCN-EFFET-2\",\"dueOn\":\"" + inTwoMonths + "\"}");
		mockMvc.perform(get("/api/effects").with(COMMERCIAL).param("status", "EN_PORTEFEUILLE"))
			.andExpect(jsonPath("$.effects[?(@.paymentId == " + id + ")].due", contains(false)));
		action(id, "deposit").andExpect(status().isOk());
		action(id, "clear").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("avant l'échéance")));
	}

	@Test
	void anLcnWithoutDueDateIsRefused() throws Exception {
		mockMvc.perform(post("/api/invoices/" + invoiceId + "/payments").with(COMMERCIAL).contentType(MediaType.APPLICATION_JSON)
			.content("{\"amount\":\"120\",\"method\":\"LCN\"}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Une LCN a toujours une date d'échéance."));
	}

	@Test
	void theMagasinierNeitherSeesNorChangesThePortfolio() throws Exception {
		long id = pay("{\"amount\":\"120\",\"method\":\"CHEQUE\"}");
		RequestPostProcessor magasinier = jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER"));
		mockMvc.perform(get("/api/effects").with(magasinier)).andExpect(status().isForbidden());
		mockMvc.perform(post("/api/effects/" + id + "/deposit").with(magasinier)).andExpect(status().isForbidden());
	}

	@Test
	void aDirectPaymentIsNotAnEffect() throws Exception {
		long id = pay("{\"amount\":\"120\",\"method\":\"VIREMENT\"}");
		action(id, "deposit").andExpect(status().isNotFound());
	}

}
