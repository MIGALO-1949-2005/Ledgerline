package dev.ledgerline.auth;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

// Tests purs : une horloge qu'on fait avancer à la main pour vérifier la fenêtre de 15 minutes.
class LoginThrottleTests {

	// Une horloge réglable : avance(10 min) fait comme si 10 minutes s'étaient écoulées.
	static final class ManualClock extends Clock {

		private Instant now = Instant.parse("2026-10-28T10:00:00Z");

		void advance(Duration d) {
			now = now.plus(d);
		}

		@Override
		public Instant instant() {
			return now;
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

	}

	private final ManualClock clock = new ManualClock();

	private final LoginThrottle throttle = new LoginThrottle(clock);

	private void fail(String email, String ip, int times) {
		for (int i = 0; i < times; i++) {
			throttle.failed(email, ip);
		}
	}

	@Test
	void fiveFailuresOnAnEmailBlockItFor15Minutes() {
		fail("a@test.example", "10.0.0.1", 4);
		assertThatCode(() -> throttle.check("a@test.example", "10.0.0.1")).doesNotThrowAnyException();

		throttle.failed("a@test.example", "10.0.0.1");
		assertThatThrownBy(() -> throttle.check("a@test.example", "10.0.0.2")) // même email, autre IP : bloqué aussi
			.isInstanceOfSatisfying(ResponseStatusException.class,
					e -> org.assertj.core.api.Assertions.assertThat(e.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS))
			.hasMessageContaining("Réessaie dans 15 minute(s)");

		clock.advance(Duration.ofMinutes(15));
		assertThatCode(() -> throttle.check("a@test.example", "10.0.0.1")).doesNotThrowAnyException();
	}

	@Test
	void aSuccessfulLoginResetsTheEmail() {
		fail("b@test.example", "10.0.0.1", 4);
		throttle.succeeded("b@test.example");
		fail("b@test.example", "10.0.0.1", 4);
		assertThatCode(() -> throttle.check("b@test.example", "10.0.0.1")).doesNotThrowAnyException();
	}

	@Test
	void manyEmailsFromOneAddressBlockThatAddress() {
		// 20 échecs depuis la même IP, sur 20 comptes différents (2 essais au plus par compte).
		for (int i = 0; i < 10; i++) {
			fail("user" + i + "@test.example", "10.0.0.9", 2);
		}
		assertThatThrownBy(() -> throttle.check("nouveau@test.example", "10.0.0.9")).isInstanceOf(ResponseStatusException.class);
		assertThatCode(() -> throttle.check("nouveau@test.example", "10.0.0.10")).doesNotThrowAnyException();
	}

	@Test
	void oldFailuresSlideOutOfTheWindow() {
		fail("c@test.example", "10.0.0.1", 3);
		clock.advance(Duration.ofMinutes(10));
		fail("c@test.example", "10.0.0.1", 2); // 5 en tout, mais les 3 premiers ont 10 min
		assertThatThrownBy(() -> throttle.check("c@test.example", "10.0.0.1")).hasMessageContaining("5 minute(s)");
		clock.advance(Duration.ofMinutes(6)); // les 3 premiers sortent de la fenêtre : il n'en reste que 2
		assertThatCode(() -> throttle.check("c@test.example", "10.0.0.1")).doesNotThrowAnyException();
	}

}
