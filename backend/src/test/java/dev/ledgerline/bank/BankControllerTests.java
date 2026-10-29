package dev.ledgerline.bank;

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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

// Vraie base locale ; @Transactional annule chaque test. Libellés « TEST-BQ » et année 2031 : rien d'autre ne s'y trouve.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BankControllerTests {

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	private static final String STATEMENT = """
			Date;Libellé;Montant
			02/01/2031;TEST-BQ VIREMENT RECU;1 200,00
			03/01/2031;TEST-BQ FRAIS;-5,00
			03/01/2031;TEST-BQ FRAIS;-5,00
			""";

	@Autowired
	private MockMvc mockMvc;

	private ResultActions importCsv(RequestPostProcessor who, String csv) throws Exception {
		String json = csv.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
		return mockMvc.perform(post("/api/bank/statement").with(who).contentType(MediaType.APPLICATION_JSON)
			.content("{\"csv\":\"" + json + "\"}"));
	}

	private ResultActions january() throws Exception {
		return mockMvc.perform(get("/api/bank/statement").with(ADMIN).param("from", "2031-01-01").param("to", "2031-01-31"));
	}

	@Test
	void importsEachOperationOnceEvenWhenTheSameFileComesBack() throws Exception {
		// Deux frais identiques le même jour : deux vraies opérations, toutes deux importées.
		importCsv(ADMIN, STATEMENT).andExpect(status().isOk())
			.andExpect(jsonPath("$.imported").value(3))
			.andExpect(jsonPath("$.skipped").value(0));
		// Même relevé, plus une nouvelle ligne : seule la nouvelle entre.
		importCsv(ADMIN, STATEMENT + "04/01/2031;TEST-BQ CHEQUE REMIS;300,00\n").andExpect(status().isOk())
			.andExpect(jsonPath("$.imported").value(1))
			.andExpect(jsonPath("$.skipped").value(3));

		january().andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(4))
			.andExpect(jsonPath("$[0].label").value("TEST-BQ VIREMENT RECU"))
			.andExpect(jsonPath("$[0].amount").value("1200.00"))
			.andExpect(jsonPath("$[0].matched").value(false))
			.andExpect(jsonPath("$[1].amount").value("-5.00"));
	}

	@Test
	void aBadLineRejectsTheWholeFile() throws Exception {
		importCsv(ADMIN, STATEMENT + "05/01/2031;TEST-BQ ERREUR;douze\n")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("Ligne 5 : montant « douze » illisible."));
		january().andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void theBankIsForAdmins() throws Exception {
		importCsv(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL")), STATEMENT).andExpect(status().isForbidden());
		mockMvc.perform(get("/api/bank/statement").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER")))
			.param("from", "2031-01-01").param("to", "2031-01-31")).andExpect(status().isForbidden());
		importCsv(ADMIN, "").andExpect(status().isBadRequest());
	}

}
