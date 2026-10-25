package dev.ledgerline.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

import dev.ledgerline.user.AppUser.Role;
import dev.ledgerline.user.UserRequest;
import dev.ledgerline.user.UserService;

// Vrais jetons obtenus par /api/auth/login : on teste toute la chaîne connexion → rôle → droit.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SecurityTests {

	// Valeur de test, uniquement pour ces comptes créés puis annulés à chaque test.
	private static final String PASSWORD = "motdepasse-de-test";

	private static final String PRODUCT = """
			{"reference":"SEC-001","name":"Produit test","unit":"PIECE","unitPrice":"1.00","vatRate":"20"}""";

	private static final String PARTNER = """
			{"type":"CLIENT","name":"Client test"}""";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserService userService;

	@BeforeEach
	void users() {
		userService.create(new UserRequest("Admin Test", "admin.test@ledgerline.example", PASSWORD, Role.ADMIN));
		userService.create(new UserRequest("Commercial Test", "commercial.test@ledgerline.example", PASSWORD, Role.COMMERCIAL));
		userService.create(new UserRequest("Magasinier Test", "magasin.test@ledgerline.example", PASSWORD, Role.MAGASINIER));
	}

	private ResultActions login(String email, String password) throws Exception {
		return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
	}

	private String token(String email) throws Exception {
		String body = login(email, PASSWORD).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.token");
	}

	private ResultActions as(String email, MockHttpServletRequestBuilder request) throws Exception {
		return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(email)));
	}

	private static MockHttpServletRequestBuilder postJson(String url, String json) {
		return post(url).contentType(MediaType.APPLICATION_JSON).content(json);
	}

	@Test
	void loginGivesATokenThatSaysWhoIAm() throws Exception {
		login("Commercial.Test@ledgerline.example", PASSWORD)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.token").isString())
			.andExpect(jsonPath("$.user.role").value("COMMERCIAL"))
			.andExpect(jsonPath("$.user.passwordHash").doesNotExist());

		as("commercial.test@ledgerline.example", get("/api/auth/me"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Commercial Test"));
	}

	@Test
	void wrongPasswordAndUnknownEmailGetTheSameAnswer() throws Exception {
		login("commercial.test@ledgerline.example", "mauvais-mot-de-passe").andExpect(status().isUnauthorized());
		login("personne@ledgerline.example", PASSWORD).andExpect(status().isUnauthorized());
	}

	@Test
	void withoutTokenOnlyHelloIsOpen() throws Exception {
		mockMvc.perform(get("/api/hello")).andExpect(status().isOk());
		mockMvc.perform(get("/api/products")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/partners").header(HttpHeaders.AUTHORIZATION, "Bearer faux.jeton.ici"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void commercialAddsContactsButNotProducts() throws Exception {
		as("commercial.test@ledgerline.example", postJson("/api/partners", PARTNER)).andExpect(status().isCreated());
		as("commercial.test@ledgerline.example", postJson("/api/products", PRODUCT)).andExpect(status().isForbidden());
		as("commercial.test@ledgerline.example", get("/api/products")).andExpect(status().isOk());
	}

	@Test
	void magasinierAddsProductsButNotContacts() throws Exception {
		as("magasin.test@ledgerline.example", postJson("/api/products", PRODUCT)).andExpect(status().isCreated());
		as("magasin.test@ledgerline.example", postJson("/api/partners", PARTNER)).andExpect(status().isForbidden());
	}

	@Test
	void onlyAdminManagesUsers() throws Exception {
		String newUser = """
				{"name":"Nouveau Test","email":"nouveau.test@ledgerline.example","password":"%s","role":"MAGASINIER"}"""
			.formatted(PASSWORD);

		as("commercial.test@ledgerline.example", get("/api/users")).andExpect(status().isForbidden());
		as("admin.test@ledgerline.example", postJson("/api/users", newUser))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.role").value("MAGASINIER"))
			.andExpect(jsonPath("$.passwordHash").doesNotExist());
		as("admin.test@ledgerline.example", postJson("/api/users", newUser)).andExpect(status().isConflict());
		as("admin.test@ledgerline.example", postJson("/api/users", newUser.replace(PASSWORD, "court")))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.password").exists());
	}

}
