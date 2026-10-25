package dev.ledgerline.audit;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import dev.ledgerline.PageResponse;

// Écrit et relit le journal d'audit. Pas d'entité JPA : une table qu'on ne fait qu'ajouter, deux requêtes SQL suffisent.
@Service
public class AuditLog {

	public record AuditEvent(long id, Instant at, String actor, String method, String path, int status) {
	}

	private final JdbcTemplate jdbc;

	private final Clock clock;

	public AuditLog(JdbcTemplate jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	public void record(String actor, String method, String path, int status) {
		jdbc.update("INSERT INTO audit_event (at, actor, method, path, status) VALUES (?, ?, ?, ?, ?)",
				Timestamp.from(Instant.now(clock)), cut(actor, 254), method, cut(path, 300), status);
	}

	// Une page du journal, la plus récente d'abord ; « actor » filtre sur une partie de l'email.
	// En SQL pur : LIMIT = taille de la page, OFFSET = combien de lignes sauter. Le « ? » protège de l'injection SQL.
	public PageResponse<AuditEvent> page(String actor, PageRequest page) {
		String pattern = "%" + (actor == null ? "" : actor.trim().toLowerCase()) + "%";
		long total = jdbc.queryForObject("SELECT count(*) FROM audit_event WHERE lower(actor) LIKE ?", Long.class, pattern);
		List<AuditEvent> rows = jdbc.query(
				"SELECT id, at, actor, method, path, status FROM audit_event WHERE lower(actor) LIKE ?"
						+ " ORDER BY at DESC, id DESC LIMIT ? OFFSET ?",
				(rs, i) -> new AuditEvent(rs.getLong("id"), rs.getTimestamp("at").toInstant(), rs.getString("actor"),
						rs.getString("method"), rs.getString("path"), rs.getInt("status")),
				pattern, page.getPageSize(), page.getOffset());
		return new PageResponse<>(rows, page.getPageNumber(), page.getPageSize(), total,
				(int) ((total + page.getPageSize() - 1) / page.getPageSize()));
	}

	private static String cut(String s, int max) {
		return s.length() <= max ? s : s.substring(0, max);
	}

}
