package dev.ledgerline;

import java.time.Clock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class BackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(BackendApplication.class, args);
	}

	// L'heure « officielle » de l'appli. Un test peut la remplacer par une date fixe.
	@Bean
	Clock clock() {
		return Clock.systemDefaultZone();
	}

}
