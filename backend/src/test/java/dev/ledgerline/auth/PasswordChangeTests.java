package dev.ledgerline.auth;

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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;

import dev.ledgerline.user.AppUser;
import dev.ledgerline.user.AppUserRepository;
import dev.ledgerline.user.UserRequest;
import dev.ledgerline.user.UserService;

// Utilise la vraie base locale ; @Transactional annule chaque test. Mots de passe de test uniquement.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PasswordChangeTests {

	private static final String EMAIL = "motdepasse.test@ledgerline.example";

	private static final String OLD = "ancien-mot-de-passe-test";

	private static final RequestPostProcessor ME =
			jwt().jwt(j -> j.subject(EMAIL)).authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserService userService;

	@Autowired
	private AppUserRepository users;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private EntityManager entityManager;

	@BeforeEach
	void aUser() {
		userService.create(new UserRequest("Test Mot de passe", EMAIL, OLD, AppUser.Role.MAGASINIER));
	}

	private ResultActions change(String current, String next) throws Exception {
		return mockMvc.perform(post("/api/auth/password").with(ME).contentType(MediaType.APPLICATION_JSON)
			.content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}"));
	}

	private String hash() {
		return users.findByEmail(EMAIL).orElseThrow().getPasswordHash();
	}

	@Test
	void anyUserChangesTheirOwnPasswordWithTheOldOne() throws Exception {
		change(OLD, "nouveau-mot-de-passe-test").andExpect(status().isNoContent());
		assertThat(passwordEncoder.matches("nouveau-mot-de-passe-test", hash())).isTrue();
		assertThat(passwordEncoder.matches(OLD, hash())).isFalse();
		assertThat(hash()).doesNotContain("nouveau"); // seule l'empreinte est stockée
	}

	@Test
	void aWrongCurrentPasswordChangesNothing() throws Exception {
		String before = hash();
		change("pas-le-bon-mot-de-passe", "nouveau-mot-de-passe-test")
			.andExpect(status().isBadRequest()) // 400 et non 401 : on reste connecté
			.andExpect(jsonPath("$.message").value("Mot de passe actuel incorrect."));
		assertThat(hash()).isEqualTo(before);
	}

	@Test
	void theNewPasswordFollowsTheRules() throws Exception {
		change(OLD, "court").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.newPassword").value("Le mot de passe fait entre 12 et 72 caractères."));
		change(OLD, OLD).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("Le nouveau mot de passe doit être différent de l'actuel."));
	}

	@Test
	void nobodyChangesAPasswordWithoutBeingLoggedIn() throws Exception {
		mockMvc.perform(post("/api/auth/password").contentType(MediaType.APPLICATION_JSON)
			.content("{\"currentPassword\":\"" + OLD + "\",\"newPassword\":\"nouveau-mot-de-passe-test\"}"))
			.andExpect(status().isUnauthorized());
	}

	// Vrais jetons (pas de jwt() simulé) : le contrôle de session en base est dans le décodeur.
	private String login() throws Exception {
		return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"" + EMAIL + "\",\"password\":\"" + OLD + "\"}"))
			.andExpect(status().isOk()).andReturn().getResponse().getCookie(AuthCookie.NAME).getValue();
	}

	private ResultActions me(String token) throws Exception {
		return mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	@Test
	void changingThePasswordClosesTheOtherSessions() throws Exception {
		String otherPc = login();
		String here = login();
		String fresh = mockMvc.perform(post("/api/auth/password").header(HttpHeaders.AUTHORIZATION, "Bearer " + here)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"currentPassword\":\"" + OLD + "\",\"newPassword\":\"nouveau-mot-de-passe-test\"}"))
			.andExpect(status().isNoContent()).andReturn().getResponse().getCookie(AuthCookie.NAME).getValue();
		me(otherPc).andExpect(status().isUnauthorized());
		me(here).andExpect(status().isUnauthorized());
		me(fresh).andExpect(status().isOk()); // celui qui vient de changer reste connecté
	}

	@Test
	void aDemotedOrDeletedUserLosesTheirSession() throws Exception {
		String token = login();
		me(token).andExpect(status().isOk());
		jdbc.update("UPDATE app_user SET role = 'COMMERCIAL' WHERE email = ?", EMAIL);
		entityManager.clear();
		me(token).andExpect(status().isUnauthorized()); // le jeton dit encore MAGASINIER
		String again = login();
		jdbc.update("DELETE FROM app_user WHERE email = ?", EMAIL);
		entityManager.clear();
		me(again).andExpect(status().isUnauthorized());
	}

}
