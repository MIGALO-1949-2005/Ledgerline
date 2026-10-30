package dev.ledgerline;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import dev.ledgerline.auth.SecurityConfig;
import dev.ledgerline.user.AppUserRepository;

// Avec les vraies règles de sécurité : /api/hello doit rester ouvert sans jeton.
@WebMvcTest(HelloController.class)
@Import(SecurityConfig.class)
class HelloControllerTests {

	@Autowired
	private MockMvc mockMvc;

	// Le décodeur de jetons relit les utilisateurs en base ; ici, pas de base : un faux suffit (aucun jeton).
	@MockitoBean
	private AppUserRepository users;

	@Test
	void helloReturnsBonjour() throws Exception {
		mockMvc.perform(get("/api/hello"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.message").value("Bonjour"));
	}

}
