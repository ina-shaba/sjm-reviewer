package de.tum.cit.aet.sjmreviewer.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.HeaderWriterFilter;
import tools.jackson.databind.ObjectMapper;

import java.net.InetAddress;
import java.net.UnknownHostException;

@Configuration
public class SecurityConfig {

	private static final String CSP = "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; "
			+ "img-src 'self' data:; font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'self'; "
			+ "frame-ancestors 'none'";

	@Bean
	SecurityFilterChain filterChain(HttpSecurity http, AppProperties props, ObjectMapper json,
			@Value("${server.address:}") String address) throws Exception {
		requireLocal(address, props.loopbackPublished());
		return http.csrf(AbstractHttpConfigurer::disable)
				.logout(AbstractHttpConfigurer::disable)
				.headers(headers -> headers.frameOptions(frame -> frame.deny())
						.contentSecurityPolicy(csp -> csp.policyDirectives(CSP)))
				.addFilterAfter(new AppHeaderFilter(json), HeaderWriterFilter.class)
				.authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
				.build();
	}

	// otherwise Spring Boot creates a default user with a generated password
	@Bean
	UserDetailsService noUsers() {
		return username -> {
			throw new UsernameNotFoundException(username);
		};
	}

	static void requireLocal(String address, boolean loopbackPublished) {
		if (!isLoopback(address) && !loopbackPublished) {
			throw new IllegalStateException("SJM Reviewer has no login, but the server would listen on "
					+ (address == null || address.isBlank() ? "every address" : address) + ". Start it with "
					+ "SERVER_ADDRESS=127.0.0.1, or in Docker publish its port on 127.0.0.1 only and set "
					+ "APP_LOOPBACK_PUBLISHED=true, as compose.yaml does.");
		}
	}

	static boolean isLoopback(String address) {
		if (address == null || address.isBlank()) {
			return false;
		}
		try {
			return InetAddress.getByName(address.strip()).isLoopbackAddress();
		}
		catch (UnknownHostException e) {
			return false;
		}
	}
}
