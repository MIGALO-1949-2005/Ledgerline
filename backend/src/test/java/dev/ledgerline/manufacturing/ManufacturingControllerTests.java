package dev.ledgerline.manufacturing;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;
import dev.ledgerline.stock.StockDtos.MoveRequest;
import dev.ledgerline.stock.StockMove;
import dev.ledgerline.stock.StockService;

// Utilise la vraie base locale ; @Transactional annule chaque test, la base reste propre.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ManufacturingControllerTests {

	private static final RequestPostProcessor MAGASINIER = jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ProductRepository products;

	@Autowired
	private StockService stock;

	private Product panel;

	private Product sheet;

	private Product screw;

	@BeforeEach
	void data() {
		panel = products.save(product("FAB-PANNEAU", Product.Unit.PIECE));
		sheet = products.save(product("FAB-TOLE", Product.Unit.M2));
		screw = products.save(product("FAB-VIS", Product.Unit.PIECE));
		stock.move(new MoveRequest(sheet.getId(), StockMove.Type.IN, new BigDecimal("10"), "Stock de test"));
		stock.move(new MoveRequest(screw.getId(), StockMove.Type.IN, new BigDecimal("100"), "Stock de test"));
	}

	private static Product product(String reference, Product.Unit unit) {
		Product p = new Product();
		p.setReference(reference);
		p.setName("Produit " + reference);
		p.setUnit(unit);
		p.setUnitPrice(new BigDecimal("1.00"));
		p.setVatRate(new BigDecimal("20"));
		return p;
	}

	private ResultActions setBom(Product product, String linesJson) throws Exception {
		return mockMvc.perform(put("/api/products/" + product.getId() + "/bom").with(MAGASINIER)
			.contentType(MediaType.APPLICATION_JSON).content("{\"lines\":[" + linesJson + "]}"));
	}

	private String line(Product component, String quantity) {
		return "{\"componentId\":%d,\"quantity\":\"%s\"}".formatted(component.getId(), quantity);
	}

	// 1 panneau = 0,5 m² de tôle + 8 vis.
	private void panelBom() throws Exception {
		setBom(panel, line(sheet, "0.5") + "," + line(screw, "8")).andExpect(status().isOk());
	}

	private Long plan(String quantity) throws Exception {
		String body = mockMvc.perform(post("/api/manufacturing").with(MAGASINIER).contentType(MediaType.APPLICATION_JSON)
			.content("{\"productId\":%d,\"quantity\":\"%s\"}".formatted(panel.getId(), quantity)))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.id")).longValue();
	}

	private ResultActions available(Product p, String expected) throws Exception {
		return mockMvc.perform(get("/api/stock").with(MAGASINIER))
			.andExpect(jsonPath("$[?(@.reference == '%s')].available".formatted(p.getReference())).value(expected));
	}

	@Test
	void bomIsSavedAndReplaced() throws Exception {
		panelBom();
		mockMvc.perform(get("/api/products/" + panel.getId() + "/bom").with(MAGASINIER))
			.andExpect(jsonPath("$.lines.length()").value(2))
			.andExpect(jsonPath("$.lines[0].reference").value("FAB-TOLE"))
			.andExpect(jsonPath("$.lines[0].quantity").value("0.5"));

		setBom(panel, line(screw, "4")).andExpect(jsonPath("$.lines.length()").value(1));
		setBom(panel, "").andExpect(jsonPath("$.lines.length()").value(0));
	}

	@Test
	void aProductCannotBeMadeOfItself() throws Exception {
		setBom(panel, line(panel, "1")).andExpect(status().isConflict());
		// Boucle indirecte : panneau ← tôle, puis tôle ← panneau.
		setBom(panel, line(sheet, "1")).andExpect(status().isOk());
		setBom(sheet, line(panel, "1"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Boucle impossible : FAB-TOLE ne peut pas entrer dans sa propre fabrication."));
		setBom(panel, line(screw, "1") + "," + line(screw, "2")).andExpect(status().isConflict());
	}

	@Test
	void completingAnOrderConsumesComponentsAndProducesTheProduct() throws Exception {
		panelBom();
		Long id = plan("10");
		mockMvc.perform(get("/api/manufacturing/" + id).with(MAGASINIER))
			.andExpect(jsonPath("$.status").value("PLANIFIE"))
			.andExpect(jsonPath("$.components[?(@.reference == 'FAB-TOLE')].quantity").value("5"))
			.andExpect(jsonPath("$.components[?(@.reference == 'FAB-VIS')].quantity").value("80"));
		available(panel, "0"); // planifier ne bouge pas le stock

		mockMvc.perform(post("/api/manufacturing/" + id + "/complete").with(MAGASINIER))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("TERMINE"));
		available(sheet, "5");
		available(screw, "20");
		available(panel, "10");

		mockMvc.perform(post("/api/manufacturing/" + id + "/complete").with(MAGASINIER)).andExpect(status().isConflict());
	}

	@Test
	void missingComponentBlocksEverything() throws Exception {
		panelBom();
		Long id = plan("13"); // 104 vis nécessaires, 100 en stock
		mockMvc.perform(post("/api/manufacturing/" + id + "/complete").with(MAGASINIER))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Stock insuffisant pour FAB-VIS : 100 disponible(s), 104 demandé(s)."));
		available(sheet, "10");
		available(panel, "0");
	}

	@Test
	void aProductWithoutBomCannotBeManufactured() throws Exception {
		mockMvc.perform(post("/api/manufacturing").with(MAGASINIER).contentType(MediaType.APPLICATION_JSON)
			.content("{\"productId\":%d,\"quantity\":\"1\"}".formatted(panel.getId())))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("FAB-PANNEAU n'a pas de nomenclature : on ne sait pas de quoi il est fait."));
	}

	@Test
	void commercialNeitherReadsNorManufactures() throws Exception {
		RequestPostProcessor commercial = jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL"));
		mockMvc.perform(put("/api/products/" + panel.getId() + "/bom").with(commercial)
			.contentType(MediaType.APPLICATION_JSON).content("{\"lines\":[]}")).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/manufacturing").with(commercial)).andExpect(status().isForbidden());
	}

}
