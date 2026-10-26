package dev.ledgerline.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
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
import dev.ledgerline.stock.StockDtos.MoveRequest;
import dev.ledgerline.stock.StockMove;
import dev.ledgerline.stock.StockService;

// Utilise la vraie base locale ; @Transactional annule chaque test.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DeliveryControllerTests {

	private static final RequestPostProcessor MAGASINIER = jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER"));

	private static final RequestPostProcessor COMMERCIAL = jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL"));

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

	private Long orderId;

	private Long sheetLine;

	private Long screwLine;

	private Product product(String reference, String price) {
		Product p = new Product();
		p.setReference(reference);
		p.setName("Produit " + reference);
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal(price));
		p.setVatRate(new BigDecimal("20"));
		p = products.save(p);
		stock.move(new MoveRequest(p.getId(), StockMove.Type.IN, new BigDecimal("100"), "Stock de test"));
		return p;
	}

	// Commande de 10 tôles à 100 HT et 4 vis à 5 HT.
	@BeforeEach
	void anOrder() {
		Product sheet = product("BL-TOLE", "100.00");
		Product screw = product("BL-VIS", "5.00");
		Partner client = partners.save(new Partner(Partner.Type.CLIENT, "Client BL Test", null, null, null));
		Long quoteId = sales.createQuote(new QuoteRequest(client.getId(), List.of(
				new LineRequest(sheet.getId(), BigDecimal.TEN), new LineRequest(screw.getId(), new BigDecimal("4"))))).id();
		sales.send(quoteId);
		sales.accept(quoteId);
		sales.convertToOrder(quoteId);
		SalesOrder order = orders.findAll().stream().filter(o -> o.getQuote().getId().equals(quoteId)).findFirst().orElseThrow();
		orderId = order.getId();
		sheetLine = order.getQuote().getLines().get(0).getId();
		screwLine = order.getQuote().getLines().get(1).getId();
	}

	private ResultActions deliver(String lines) throws Exception {
		return mockMvc.perform(post("/api/orders/" + orderId + "/deliveries").with(MAGASINIER)
			.contentType(MediaType.APPLICATION_JSON).content("{\"lines\":[" + lines + "]}"));
	}

	private String line(Long quoteLineId, String quantity) {
		return "{\"quoteLineId\":" + quoteLineId + ",\"quantity\":\"" + quantity + "\"}";
	}

	private ResultActions invoice() throws Exception {
		return mockMvc.perform(post("/api/orders/" + orderId + "/invoice").with(COMMERCIAL));
	}

	@Test
	void anOrderIsDeliveredInSeveralParts() throws Exception {
		deliver(line(sheetLine, "6")).andExpect(status().isCreated())
			.andExpect(jsonPath("$.state").value("PARTIELLE"))
			.andExpect(jsonPath("$.lines[0].delivered").value("6"))
			.andExpect(jsonPath("$.lines[0].remaining").value("4"))
			.andExpect(jsonPath("$.notes[0].number").value(org.hamcrest.Matchers.startsWith("BL-")));
		deliver(line(sheetLine, "4") + "," + line(screwLine, "4"))
			.andExpect(jsonPath("$.state").value("COMPLETE"))
			.andExpect(jsonPath("$.notes.length()").value(2));
		mockMvc.perform(get("/api/orders").with(COMMERCIAL))
			.andExpect(jsonPath("$[?(@.id == " + orderId + ")].delivery", contains("COMPLETE")));
	}

	@Test
	void neverDeliverMoreThanOrdered() throws Exception {
		deliver(line(sheetLine, "6")).andExpect(status().isCreated());
		deliver(line(sheetLine, "5")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Trop livré pour BL-TOLE : il reste 4 à livrer."));
		deliver(line(sheetLine, "1") + "," + line(sheetLine, "1")).andExpect(status().isConflict()); // ligne en double
		deliver(line(999_999_999L, "1")).andExpect(status().isConflict()); // pas une ligne de cette commande
		deliver(line(sheetLine, "0")).andExpect(status().isBadRequest());
	}

	@Test
	void onlyWhatIsDeliveredIsInvoiced() throws Exception {
		deliver(line(sheetLine, "6")).andExpect(status().isCreated());
		String first = invoice().andExpect(status().isCreated())
			.andExpect(jsonPath("$.lines.length()").value(1))
			.andExpect(jsonPath("$.lines[0].quantity").value("6"))
			.andExpect(jsonPath("$.totalExclVat").value("600.00"))
			.andExpect(jsonPath("$.deliveryRefs").value(org.hamcrest.Matchers.startsWith("BL-")))
			.andReturn().getResponse().getContentAsString();
		invoice().andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("déjà facturées")));

		deliver(line(sheetLine, "4") + "," + line(screwLine, "4")).andExpect(status().isCreated());
		invoice().andExpect(status().isCreated())
			.andExpect(jsonPath("$.totalExclVat").value("420.00")); // 4 × 100 + 4 × 5
		mockMvc.perform(get("/api/orders").with(COMMERCIAL))
			.andExpect(jsonPath("$[?(@.id == " + orderId + ")].invoices.length()", contains(2)));
		mockMvc.perform(get("/api/orders/" + orderId + "/deliveries").with(COMMERCIAL))
			.andExpect(jsonPath("$.notes[0].invoiceNumber").value((String) JsonPath.read(first, "$.summary.number")));
	}

	@Test
	void anOrderInvoicedWholeHasItsLaterDeliveriesCovered() throws Exception {
		invoice().andExpect(status().isCreated()).andExpect(jsonPath("$.totalExclVat").value("1020.00"));
		deliver(line(sheetLine, "10") + "," + line(screwLine, "4"))
			.andExpect(jsonPath("$.notes[0].invoiceNumber").isString());
		invoice().andExpect(status().isConflict()); // rien de plus à facturer
	}

	@Test
	void theDeliveryNotePrintsWithoutPrices() throws Exception {
		String body = deliver(line(sheetLine, "6")).andReturn().getResponse().getContentAsString();
		long noteId = ((Number) JsonPath.read(body, "$.notes[0].id")).longValue();
		byte[] pdf = mockMvc.perform(get("/api/deliveries/" + noteId + "/pdf").with(COMMERCIAL))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		String text = new com.lowagie.text.pdf.parser.PdfTextExtractor(new com.lowagie.text.pdf.PdfReader(pdf)).getTextFromPage(1);
		assertThat(text).contains("BON DE LIVRAISON BL-").contains("Client BL Test").contains("Signature et cachet du client")
			.doesNotContain("100.00");
	}

	@Test
	void deliveringIsAWarehouseJob() throws Exception {
		mockMvc.perform(post("/api/orders/" + orderId + "/deliveries").with(COMMERCIAL)
			.contentType(MediaType.APPLICATION_JSON).content("{\"lines\":[" + line(sheetLine, "1") + "]}"))
			.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/orders/" + orderId + "/deliveries").with(COMMERCIAL)).andExpect(status().isOk());
	}

}
