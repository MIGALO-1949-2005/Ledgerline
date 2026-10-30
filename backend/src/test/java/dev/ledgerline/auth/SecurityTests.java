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

import jakarta.servlet.http.Cookie;
import org.springframework.transaction.annotation.Transactional;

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

	// La réponse dépose DEUX cookies (XSRF-TOKEN et le jeton) : on prend celui du jeton.
	private static String authSetCookie(ResultActions result) {
		return result.andReturn().getResponse().getHeaders(HttpHeaders.SET_COOKIE).stream()
			.filter(c -> c.startsWith(AuthCookie.NAME + "="))
			.findFirst()
			.orElseThrow(() -> new AssertionError("pas de cookie " + AuthCookie.NAME));
	}

	// Le jeton n'est plus dans la réponse : on le lit dans le cookie déposé par le serveur.
	private String token(String email) throws Exception {
		String setCookie = authSetCookie(login(email, PASSWORD).andExpect(status().isOk()));
		return setCookie.substring((AuthCookie.NAME + "=").length(), setCookie.indexOf(';'));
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
			.andExpect(jsonPath("$.token").doesNotExist())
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

	// Après 5 échecs, même le bon mot de passe est refusé (429). Adresse IP à part : les autres tests
	// partagent 127.0.0.1 et ne doivent pas hériter de ces échecs.
	@Test
	void tooManyFailuresBlockTheAccountForAWhile() throws Exception {
		userService.create(new UserRequest("Bloqué Test", "bloque.test@ledgerline.example", PASSWORD, Role.COMMERCIAL));
		for (int i = 0; i < LoginThrottle.MAX_PER_EMAIL; i++) {
			loginFrom("10.9.9.9", "bloque.test@ledgerline.example", "mauvais-mot-de-passe").andExpect(status().isUnauthorized());
		}
		loginFrom("10.9.9.9", "bloque.test@ledgerline.example", PASSWORD)
			.andExpect(status().isTooManyRequests())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("Trop d'essais de connexion")));
	}

	private ResultActions loginFrom(String ip, String email, String password) throws Exception {
		return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password))
			.with(r -> {
				r.setRemoteAddr(ip);
				return r;
			}));
	}

	@Test
	void withoutTokenOnlyHelloIsOpen() throws Exception {
		mockMvc.perform(get("/api/hello")).andExpect(status().isOk());
		mockMvc.perform(get("/api/products")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/partners").header(HttpHeaders.AUTHORIZATION, "Bearer faux.jeton.ici"))
			.andExpect(status().isUnauthorized());
	}

	// Moindre privilège en lecture : chacun voit ce dont son métier a besoin, pas plus.
	@Test
	void eachRoleReadsOnlyWhatItsJobNeeds() throws Exception {
		String commercial = "commercial.test@ledgerline.example", magasinier = "magasin.test@ledgerline.example";
		for (String url : new String[] { "/api/quotes", "/api/invoices", "/api/reminders", "/api/effects" }) {
			as(commercial, get(url)).andExpect(status().isOk());
			as(magasinier, get(url)).andExpect(status().isForbidden());
		}
		for (String url : new String[] { "/api/purchases", "/api/supplier-invoices", "/api/manufacturing" }) {
			as(magasinier, get(url)).andExpect(status().isOk());
			as(commercial, get(url)).andExpect(status().isForbidden());
		}
		for (String url : new String[] { "/api/products", "/api/partners", "/api/orders", "/api/stock" }) {
			as(commercial, get(url)).andExpect(status().isOk());
			as(magasinier, get(url)).andExpect(status().isOk());
		}
		as(magasinier, get("/api/invoices/1/pdf")).andExpect(status().isForbidden());
		as(commercial, get("/api/purchases/1")).andExpect(status().isForbidden());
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

	// --- Cookie HttpOnly + CSRF ---

	private Cookie authCookie(String email) throws Exception {
		return new Cookie(AuthCookie.NAME, token(email));
	}

	// Le navigateur reçoit XSRF-TOKEN avec n'importe quelle réponse ; Angular le renvoie dans l'en-tête X-XSRF-TOKEN.
	private Cookie xsrfCookie() throws Exception {
		return mockMvc.perform(get("/api/hello")).andReturn().getResponse().getCookie("XSRF-TOKEN");
	}

	@Test
	void loginSetsAProtectedCookie() throws Exception {
		String setCookie = authSetCookie(login("commercial.test@ledgerline.example", PASSWORD));
		org.assertj.core.api.Assertions.assertThat(setCookie)
			.startsWith(AuthCookie.NAME + "=")
			.contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api", "Max-Age=28800");
	}

	@Test
	void theCookieAloneOpensTheApi() throws Exception {
		mockMvc.perform(get("/api/auth/me").cookie(authCookie("commercial.test@ledgerline.example")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.role").value("COMMERCIAL"));
	}

	@Test
	void writingWithTheCookieNeedsTheCsrfHeader() throws Exception {
		Cookie auth = authCookie("commercial.test@ledgerline.example");
		Cookie xsrf = xsrfCookie();

		// Sans l'en-tête : c'est exactement ce que ferait un autre site qui piège le navigateur → refusé.
		mockMvc.perform(postJson("/api/partners", PARTNER).cookie(auth, xsrf)).andExpect(status().isForbidden());
		// Avec l'en-tête recopié du cookie XSRF-TOKEN (ce que fait Angular) → accepté.
		mockMvc.perform(postJson("/api/partners", PARTNER).cookie(auth, xsrf).header("X-XSRF-TOKEN", xsrf.getValue()))
			.andExpect(status().isCreated());
	}

	@Test
	void logoutClearsTheCookie() throws Exception {
		Cookie xsrf = xsrfCookie();
		String setCookie = authSetCookie(mockMvc.perform(post("/api/auth/logout")
				.cookie(authCookie("commercial.test@ledgerline.example"), xsrf).header("X-XSRF-TOKEN", xsrf.getValue()))
			.andExpect(status().isNoContent()));
		org.assertj.core.api.Assertions.assertThat(setCookie).startsWith(AuthCookie.NAME + "=;").contains("Max-Age=0");
	}

	@Test
	void anOldCookieDoesNotBlockPublicPages() throws Exception {
		Cookie stale = new Cookie(AuthCookie.NAME, "vieux.jeton.invalide");
		mockMvc.perform(get("/api/hello").cookie(stale)).andExpect(status().isOk());
		mockMvc.perform(get("/api/products").cookie(stale)).andExpect(status().isUnauthorized());
	}

}
