package dev.ledgerline.partner;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// Utilise la vraie base locale ; @Transactional annule chaque test, la base reste propre.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PartnerControllerTests {

	// Faux jeton ADMIN : ces tests vérifient les règles métier, pas la connexion.
	private static final RequestPostProcessor ADMIN =
			jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	@Autowired
	private MockMvc mockMvc;

	private ResultActions create(String json) throws Exception {
		return mockMvc.perform(post("/api/partners").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	@Test
	void createTrimsAndStoresEmptyFieldsAsNull() throws Exception {
		create("""
				{"type":"CLIENT","name":"  Client Test Zeta  ","city":"Villetest","phone":"","email":""}""")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.name").value("Client Test Zeta"))
			.andExpect(jsonPath("$.phone").doesNotExist())
			.andExpect(jsonPath("$.email").doesNotExist());
	}

	@Test
	void searchMatchesNameOrCityIgnoringCase() throws Exception {
		create("""
				{"type":"CLIENT","name":"Client Test Zeta","city":"Villetest"}""").andExpect(status().isCreated());
		create("""
				{"type":"SUPPLIER","name":"Fournisseur Test Omega","city":"Autreville"}""").andExpect(status().isCreated());

		mockMvc.perform(get("/api/partners").with(ADMIN).param("q", "zeta"))
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].name").value("Client Test Zeta"));
		mockMvc.perform(get("/api/partners").with(ADMIN).param("q", "AUTREVILLE"))
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].type").value("SUPPLIER"));
	}

	@Test
	void invalidDataReturnsFieldMessages() throws Exception {
		create("""
				{"type":"CLIENT","name":" ","phone":"abc","email":"pas-un-email"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.name").value("Le nom est obligatoire."))
			.andExpect(jsonPath("$.phone").exists())
			.andExpect(jsonPath("$.email").value("Email invalide."));
	}

	@Test
	void missingTypeIsRejected() throws Exception {
		create("""
				{"name":"Sans type"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.type").value("Le type est obligatoire."));
	}

	@Test
	void legalIdsAreStoredAndTheIceMustHaveFifteenDigits() throws Exception {
		create("""
				{"type":"CLIENT","name":"Client Test ICE","ice":"000000000000042","taxId":"00000042","tradeRegister":"Casablanca 000042"}""")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.ice").value("000000000000042"))
			.andExpect(jsonPath("$.taxId").value("00000042"))
			.andExpect(jsonPath("$.tradeRegister").value("Casablanca 000042"));
		create("""
				{"type":"CLIENT","name":"Particulier sans ICE","ice":""}""")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.ice").doesNotExist());
		create("""
				{"type":"CLIENT","name":"ICE trop court","ice":"00000000000004"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.ice").value("L'ICE fait exactement 15 chiffres."));
		create("""
				{"type":"CLIENT","name":"ICE avec lettres","ice":"00000000000004A","taxId":"12-34"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.ice").exists())
			.andExpect(jsonPath("$.taxId").exists());
	}

	@Test
	void aContactCanBeCorrectedButNotByAMagasinier() throws Exception {
		String body = create("""
				{"type":"CLIENT","name":"Client Test Zeta"}""").andReturn().getResponse().getContentAsString();
		long id = ((Number) com.jayway.jsonpath.JsonPath.read(body, "$.id")).longValue();
		String fix = """
				{"type":"CLIENT","name":"Client Test Zeta SARL","city":"Rabat","ice":"000000000000042"}""";

		mockMvc.perform(put("/api/partners/" + id).with(ADMIN).contentType(MediaType.APPLICATION_JSON).content(fix))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Client Test Zeta SARL"))
			.andExpect(jsonPath("$.ice").value("000000000000042"));
		mockMvc.perform(put("/api/partners/" + id).with(jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER")))
			.contentType(MediaType.APPLICATION_JSON).content(fix))
			.andExpect(status().isForbidden());
		mockMvc.perform(put("/api/partners/999999999").with(ADMIN).contentType(MediaType.APPLICATION_JSON).content(fix))
			.andExpect(status().isNotFound());
	}

}
