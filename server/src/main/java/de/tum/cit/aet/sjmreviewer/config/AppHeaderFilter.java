package de.tum.cit.aet.sjmreviewer.config;

import de.tum.cit.aet.sjmreviewer.dto.ApiModels.ApiError;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;

final class AppHeaderFilter extends OncePerRequestFilter {

	static final String HEADER = "X-Requested-With";

	static final String VALUE = "sjm-reviewer";

	private static final Set<String> SAFE = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

	private static final Set<String> LOCAL = Set.of("localhost", "127.0.0.1", "[::1]", "::1");

	private final ObjectMapper json;

	AppHeaderFilter(ObjectMapper json) {
		this.json = json;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String host = request.getServerName() == null ? "" : request.getServerName().toLowerCase(Locale.ROOT);
		// only requests sent to localhost, against DNS rebinding
		if (!LOCAL.contains(host)) {
			refuse(response, "SJM Reviewer only answers on this computer. Open it at localhost.");
			return;
		}
		// other websites can't send this header, so no CSRF tokens needed
		if (!SAFE.contains(request.getMethod()) && !VALUE.equals(request.getHeader(HEADER))) {
			refuse(response, "This request did not come from the app. Reload the page and try again.");
			return;
		}
		chain.doFilter(request, response);
	}

	private void refuse(HttpServletResponse response, String message) throws IOException {
		response.setStatus(HttpServletResponse.SC_FORBIDDEN);
		response.setContentType("application/json");
		response.setCharacterEncoding("UTF-8");
		response.getWriter().write(json.writeValueAsString(new ApiError(message)));
	}
}
