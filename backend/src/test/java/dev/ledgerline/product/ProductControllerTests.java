package dev.ledgerline.product;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

// Utilise la vraie base locale ; @Transactional annule chaque test, la base reste propre.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProductControllerTests {

	// Faux jeton ADMIN : ces tests vérifient les règles métier, pas la connexion.
	private static final RequestPostProcessor ADMIN =
			jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	@Autowired
	private MockMvc mockMvc;

	private void create(String json) throws Exception {
		mockMvc.perform(post("/api/products").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content(json))
			.andExpect(status().isCreated());
	}

	@Test
	void createdProductAppearsInList() throws Exception {
		create("""
				{"reference":"TEST-001","name":"Tôle exemple","unit":"M2","unitPrice":"12.50","vatRate":"20"}""");

		mockMvc.perform(get("/api/products").with(ADMIN))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.reference == 'TEST-001')].name").value("Tôle exemple"))
			.andExpect(jsonPath("$[?(@.reference == 'TEST-001')].unitPrice").value("12.50"));
	}

	@Test
	void duplicateReferenceIsRejected() throws Exception {
		String json = """
				{"reference":"TEST-002","name":"Vis exemple","unit":"PIECE","unitPrice":"0.10","vatRate":"20"}""";
		create(json);

		mockMvc.perform(post("/api/products").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content(json))
			.andExpect(status().isBadRequest());
	}

	@Test
	void negativePriceIsRejected() throws Exception {
		mockMvc.perform(post("/api/products").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content("""
				{"reference":"TEST-003","name":"Erreur","unit":"PIECE","unitPrice":"-1","vatRate":"20"}"""))
			.andExpect(status().isBadRequest());
	}

}
