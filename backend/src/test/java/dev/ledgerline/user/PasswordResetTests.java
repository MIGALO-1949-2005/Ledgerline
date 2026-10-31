package dev.ledgerline.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import dev.ledgerline.auth.AuthCookie;

// Utilise la vraie base locale ; @Transactional annule chaque test. Mots de passe de test uniquement.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PasswordResetTests {

	private static final String ADMIN_EMAIL = "admin.reset.test@ledgerline.example";

	private static final String EMAIL = "oubli.test@ledgerline.example";

	private static final String OLD = "ancien-mot-de-passe-test";

	private static final String NEW = "provisoire-mot-de-passe-test";

	private static final RequestPostProcessor ADMIN =
			jwt().jwt(j -> j.subject(ADMIN_EMAIL)).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserService userService;

	@Autowired
	private JdbcTemplate jdbc;

	private Long adminId;

	private Long userId;

	@BeforeEach
	void twoUsers() {
		adminId = userService.create(new UserRequest("Test Admin", ADMIN_EMAIL, OLD, AppUser.Role.ADMIN)).id();
		userId = userService.create(new UserRequest("Test Oubli", EMAIL, OLD, AppUser.Role.MAGASINIER)).id();
	}

	private ResultActions reset(RequestPostProcessor who, Long id, String password) throws Exception {
		return mockMvc.perform(post("/api/users/" + id + "/password").with(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"password\":\"" + password + "\"}"));
	}

	private ResultActions login(String password) throws Exception {
		return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"" + EMAIL + "\",\"password\":\"" + password + "\"}"));
	}

	@Test
	void theAdminResetsAPasswordAndClosesTheSessions() throws Exception {
		String oldToken = login(OLD).andExpect(status().isOk()).andReturn().getResponse().getCookie(AuthCookie.NAME).getValue();
		reset(ADMIN, userId, NEW).andExpect(status().isNoContent());
		login(OLD).andExpect(status().isUnauthorized());
		login(NEW).andExpect(status().isOk());
		mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + oldToken))
			.andExpect(status().isUnauthorized());
		// Le Journal garde l'action, jamais le mot de passe.
		assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_event WHERE actor = ? AND path = ? AND status = 204",
				Integer.class, ADMIN_EMAIL, "/api/users/" + userId + "/password")).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_event WHERE path LIKE ? OR actor LIKE ?",
				Integer.class, "%" + NEW + "%", "%" + NEW + "%")).isZero();
	}

	@Test
	void onlyAnAdminCanReset() throws Exception {
		reset(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL")), userId, NEW).andExpect(status().isForbidden());
	}

	@Test
	void theNewPasswordFollowsTheRules() throws Exception {
		reset(ADMIN, userId, "court").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.password").value("Le mot de passe fait entre 12 et 72 caractères."));
	}

	@Test
	void anUnknownUserIsA404() throws Exception {
		reset(ADMIN, -1L, NEW).andExpect(status().isNotFound());
	}

	@Test
	void notForYourOwnAccount() throws Exception {
		reset(ADMIN, adminId, NEW).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("Pour ton propre compte, utilise Mon compte."));
	}

}
