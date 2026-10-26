package dev.ledgerline.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

// Utilise la vraie base locale ; @Transactional annule chaque test, la base reste propre.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuditControllerTests {

	private static final RequestPostProcessor ADMIN =
			jwt().jwt(j -> j.subject("admin@exemple.test")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	private static final RequestPostProcessor COMMERCIAL =
			jwt().jwt(j -> j.subject("commercial@exemple.test")).authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbc;

	private int count() {
		return jdbc.queryForObject("SELECT count(*) FROM audit_event", Integer.class);
	}

	@Test
	void aWriteIsRecordedWithWhoAndTheResult() throws Exception {
		mockMvc.perform(post("/api/partners").with(COMMERCIAL).contentType(MediaType.APPLICATION_JSON).content("""
				{"type":"CLIENT","name":"Client Test Audit"}""")).andExpect(status().isCreated());

		mockMvc.perform(get("/api/audit").with(ADMIN))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content[0].actor").value("commercial@exemple.test"))
			.andExpect(jsonPath("$.content[0].method").value("POST"))
			.andExpect(jsonPath("$.content[0].path").value("/api/partners"))
			.andExpect(jsonPath("$.content[0].status").value(201));
	}

	@Test
	void aRefusedWriteIsRecordedToo() throws Exception {
		mockMvc.perform(post("/api/partners").with(COMMERCIAL).contentType(MediaType.APPLICATION_JSON).content("""
				{"type":"CLIENT","name":" "}""")).andExpect(status().isBadRequest());

		mockMvc.perform(get("/api/audit").with(ADMIN)).andExpect(jsonPath("$.content[0].status").value(400));
	}

	@Test
	void readingIsNotRecorded() throws Exception {
		int before = count();
		mockMvc.perform(get("/api/partners").with(COMMERCIAL)).andExpect(status().isOk());
		assertThat(count()).isEqualTo(before);
	}

	@Test
	void aFailedLoginRecordsTheEmailTriedButNeverThePassword() throws Exception {
		mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
				{"email":"  Inconnu@Exemple.TEST ","password":"secret-de-test"}""")).andExpect(status().isUnauthorized());

		mockMvc.perform(get("/api/audit").with(ADMIN))
			.andExpect(jsonPath("$.content[0].actor").value("inconnu@exemple.test"))
			.andExpect(jsonPath("$.content[0].path").value("/api/auth/login"))
			.andExpect(jsonPath("$.content[0].status").value(401));
		assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_event WHERE path LIKE '%secret-de-test%'", Integer.class))
			.isZero();
	}

	@Test
	void theLogIsPagedAndFilteredByPerson() throws Exception {
		mockMvc.perform(post("/api/partners").with(COMMERCIAL).contentType(MediaType.APPLICATION_JSON).content("""
				{"type":"CLIENT","name":" "}""")).andExpect(status().isBadRequest());

		mockMvc.perform(get("/api/audit").with(ADMIN).param("actor", "COMMERCIAL@exemple").param("size", "1"))
			.andExpect(jsonPath("$.content.length()").value(1))
			.andExpect(jsonPath("$.content[0].actor").value("commercial@exemple.test"))
			.andExpect(jsonPath("$.size").value(1));
		mockMvc.perform(get("/api/audit").with(ADMIN).param("actor", "personne-de-tel@nulle.part"))
			.andExpect(jsonPath("$.totalElements").value(0));
		mockMvc.perform(get("/api/audit").with(ADMIN).param("size", "500")).andExpect(status().isBadRequest());
	}

	@Test
	void onlyAnAdminCanReadTheLog() throws Exception {
		mockMvc.perform(get("/api/audit").with(COMMERCIAL)).andExpect(status().isForbidden());
	}

	@Test
	void theDatabaseRefusesToRewriteHistory() {
		jdbc.update("INSERT INTO audit_event (at, actor, method, path, status) VALUES (now(), 'test', 'POST', '/x', 201)");
		assertThatThrownBy(() -> jdbc.update("UPDATE audit_event SET actor = 'quelqu''un d''autre'"))
			.hasMessageContaining("ne se modifie pas");
	}

}
