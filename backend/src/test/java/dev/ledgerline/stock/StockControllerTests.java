package dev.ledgerline.stock;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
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

import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;

// Utilise la vraie base locale ; @Transactional annule chaque test, la base reste propre.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StockControllerTests {

	private static final RequestPostProcessor MAGASINIER = jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ProductRepository products;

	private Product product;

	@BeforeEach
	void data() {
		Product p = new Product();
		p.setReference("STK-TEST");
		p.setName("Produit stock test");
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal("1.00"));
		p.setVatRate(new BigDecimal("20"));
		product = products.save(p);
	}

	private ResultActions move(RequestPostProcessor who, String type, String quantity) throws Exception {
		return mockMvc.perform(post("/api/stock/moves").with(who).contentType(MediaType.APPLICATION_JSON).content("""
				{"productId":%d,"type":"%s","quantity":"%s","reason":"Test"}""".formatted(product.getId(), type, quantity)));
	}

	private ResultActions level() throws Exception {
		return mockMvc.perform(get("/api/stock").with(MAGASINIER));
	}

	private static String mine(String field) {
		return "$[?(@.reference == 'STK-TEST')]." + field;
	}

	@Test
	void stockIsInsMinusOuts() throws Exception {
		level().andExpect(jsonPath(mine("available")).value("0")).andExpect(jsonPath(mine("alert")).value("RUPTURE"));

		move(MAGASINIER, "IN", "10").andExpect(status().isCreated());
		move(MAGASINIER, "OUT", "2.5").andExpect(status().isCreated());

		level().andExpect(jsonPath(mine("available")).value("7.5"));
		mockMvc.perform(get("/api/stock/" + product.getId() + "/moves").with(MAGASINIER))
			.andExpect(jsonPath("$[0].type").value("OUT"))
			.andExpect(jsonPath("$[1].type").value("IN"));
	}

	@Test
	void cannotTakeOutMoreThanAvailable() throws Exception {
		move(MAGASINIER, "IN", "3").andExpect(status().isCreated());
		move(MAGASINIER, "OUT", "4")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Stock insuffisant pour STK-TEST : 3 disponible(s), 4 demandé(s)."));
	}

	@Test
	void alertWhenStockReachesTheThreshold() throws Exception {
		move(MAGASINIER, "IN", "5").andExpect(status().isCreated());
		level().andExpect(jsonPath(mine("alert")).value(contains(nullValue())));

		mockMvc.perform(put("/api/stock/" + product.getId() + "/min-stock").with(MAGASINIER)
			.contentType(MediaType.APPLICATION_JSON).content("{\"minStock\":\"5\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.alert").value("BAS"));
	}

	@Test
	void badMovesAreRejected() throws Exception {
		move(MAGASINIER, "IN", "-1").andExpect(status().isBadRequest()).andExpect(jsonPath("$.quantity").exists());
		move(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL")), "IN", "1").andExpect(status().isForbidden());
	}

}
