package dev.ledgerline.stock;

import static org.hamcrest.Matchers.startsWith;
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

import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;

// Vraie base locale ; @Transactional annule chaque test. Coûts moyens choisis pour des écarts faciles à vérifier.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InventoryTests {

	private static final RequestPostProcessor MAGASINIER = jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ProductRepository products;

	private Product vis;

	private Product ecrou;

	private Product rondelle;

	@BeforeEach
	void data() throws Exception {
		vis = product("INV-T-VIS", "2.50");
		ecrou = product("INV-T-ECROU", "1.00");
		rondelle = product("INV-T-RONDELLE", "0.10");
		move(vis, "10");
		move(rondelle, "50");
	}

	private Product product(String reference, String avgCost) {
		Product p = new Product();
		p.setReference(reference);
		p.setName("Produit " + reference);
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal("1.00"));
		p.setVatRate(new BigDecimal("20"));
		p.setAvgCost(new BigDecimal(avgCost));
		return products.save(p);
	}

	private void move(Product p, String quantity) throws Exception {
		mockMvc.perform(post("/api/stock/moves").with(MAGASINIER).contentType(MediaType.APPLICATION_JSON).content("""
				{"productId":%d,"type":"IN","quantity":"%s","reason":"Stock de départ"}""".formatted(p.getId(), quantity)))
			.andExpect(status().isCreated());
	}

	private ResultActions count(RequestPostProcessor who, String lines) throws Exception {
		return mockMvc.perform(post("/api/stock/inventories").with(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"lines\":[" + lines + "]}"));
	}

	private static String line(Product p, String counted) {
		return "{\"productId\":%d,\"counted\":\"%s\"}".formatted(p.getId(), counted);
	}

	private ResultActions stock() throws Exception {
		return mockMvc.perform(get("/api/stock").with(MAGASINIER));
	}

	@Test
	void eachDifferenceBecomesAMoveAtTheAverageCost() throws Exception {
		// Vis : 10 prévues, 7 comptées → 3 manquent (−7.50). Écrou : 0 prévu, 4 trouvés (+4.00). Rondelle : juste.
		count(MAGASINIER, String.join(",", line(vis, "7"), line(ecrou, "4"), line(rondelle, "50")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.number").value(startsWith("INV-")))
			.andExpect(jsonPath("$.lines[0].reference").value("INV-T-VIS"))
			.andExpect(jsonPath("$.lines[0].expected").value("10"))
			.andExpect(jsonPath("$.lines[0].difference").value("-3"))
			.andExpect(jsonPath("$.lines[0].differenceValue").value("-7.50"))
			.andExpect(jsonPath("$.lines[1].difference").value("4"))
			.andExpect(jsonPath("$.lines[1].differenceValue").value("4.00"))
			.andExpect(jsonPath("$.lines[2].difference").value("0"))
			.andExpect(jsonPath("$.totalDifferenceValue").value("-3.50"));

		stock().andExpect(jsonPath("$[?(@.reference == 'INV-T-VIS')].available").value("7"))
			.andExpect(jsonPath("$[?(@.reference == 'INV-T-ECROU')].available").value("4"))
			.andExpect(jsonPath("$[?(@.reference == 'INV-T-RONDELLE')].available").value("50"));
		// L'écart est un vrai mouvement, au coût moyen ; un produit juste n'en crée pas.
		mockMvc.perform(get("/api/stock/" + vis.getId() + "/moves").with(MAGASINIER))
			.andExpect(jsonPath("$[0].type").value("OUT"))
			.andExpect(jsonPath("$[0].quantity").value("3"))
			.andExpect(jsonPath("$[0].reason").value(startsWith("Inventaire INV-")))
			.andExpect(jsonPath("$[0].unitCost").value("2.5000"));
		mockMvc.perform(get("/api/stock/" + rondelle.getId() + "/moves").with(MAGASINIER))
			.andExpect(jsonPath("$[0].reason").value("Stock de départ"));
	}

	@Test
	void theLastInventoryComesFirstInTheHistory() throws Exception {
		count(MAGASINIER, line(vis, "9")).andExpect(status().isCreated());
		count(MAGASINIER, line(vis, "8")).andExpect(status().isCreated());
		mockMvc.perform(get("/api/stock/inventories").with(MAGASINIER))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].lines[0].expected").value("9"))
			.andExpect(jsonPath("$[0].lines[0].counted").value("8"))
			.andExpect(jsonPath("$[1].lines[0].expected").value("10"));
	}

	@Test
	void badCountsAreRejected() throws Exception {
		count(MAGASINIER, String.join(",", line(vis, "1"), line(vis, "2")))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Un produit ne se compte qu'une fois par inventaire."));
		count(MAGASINIER, line(vis, "-1")).andExpect(status().isBadRequest());
		count(MAGASINIER, "").andExpect(status().isBadRequest());
		count(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL")), line(vis, "1")).andExpect(status().isForbidden());
	}

}
