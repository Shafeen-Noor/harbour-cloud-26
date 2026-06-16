package space.harbour.cloud.loadbalancer;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Servlet filter that intercepts requests matching "/api/v1/payments" and
 * redirects them using HTTP 302 Found to a healthy backend application instance
 * chosen by the load balancer service.
 */
@Component
@Order(1)
public class LoadBalancerFilter extends OncePerRequestFilter {

	private static final Logger log = LoggerFactory.getLogger(LoadBalancerFilter.class);

	private final LoadBalancerProperties properties;
	private final LoadBalancerService loadBalancerService;

	public LoadBalancerFilter(LoadBalancerProperties properties, LoadBalancerService loadBalancerService) {
		this.properties = properties;
		this.loadBalancerService = loadBalancerService;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {

		String path = request.getRequestURI();

		// Intercept payments API endpoints if load balancing is enabled
		if (properties.isEnabled() && path.startsWith("/api/v1/payments")) {
			ServerInstance chosenServer = loadBalancerService.chooseServer(request);
			if (chosenServer == null) {
				log.error("Load balancer enabled but no healthy backend instances are available.");
				response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
				response.setContentType("application/problem+json");
				response.getWriter().write("{"
						+ "\"type\":\"about:blank\","
						+ "\"title\":\"Service Unavailable\","
						+ "\"status\":503,"
						+ "\"detail\":\"No healthy backend instances available to handle the request.\""
						+ "}");
				return;
			}

			String query = request.getQueryString();
			String redirectUrl = chosenServer.getUrl() + path + (query != null ? "?" + query : "");

			log.info("Redirecting request {} to backend instance: {}", path, redirectUrl);

			response.setStatus(HttpServletResponse.SC_FOUND); // HTTP 302 Found
			response.setHeader("Location", redirectUrl);
			return;
		}

		// Otherwise, pass request through to local controller
		filterChain.doFilter(request, response);
	}
}
