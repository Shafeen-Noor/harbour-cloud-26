package space.harbour.cloud.loadbalancer;

import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Service managing registered server instances, health check scheduling,
 * and load balancing routing decision logic.
 */
@Service
public class LoadBalancerService {

	private static final Logger log = LoggerFactory.getLogger(LoadBalancerService.class);

	private final LoadBalancerProperties properties;
	private final RestClient.Builder restClientBuilder;
	private final List<ServerInstance> servers = new CopyOnWriteArrayList<>();
	private final AtomicInteger roundRobinCounter = new AtomicInteger(0);

	public LoadBalancerService(LoadBalancerProperties properties, RestClient.Builder restClientBuilder) {
		this.properties = properties;
		this.restClientBuilder = restClientBuilder;
	}

	@PostConstruct
	public void init() {
		if (properties.getServers() != null) {
			for (String url : properties.getServers()) {
				registerServer(url);
			}
		}
	}

	/**
	 * Registers a new backend server URL.
	 */
	public void registerServer(String url) {
		if (url == null || url.isBlank()) {
			return;
		}
		ServerInstance instance = new ServerInstance(url);
		if (!servers.contains(instance)) {
			servers.add(instance);
			log.info("Registered server instance: {}", instance.getUrl());
		}
	}

	/**
	 * Deregisters an existing backend server URL.
	 */
	public void deregisterServer(String url) {
		if (url == null || url.isBlank()) {
			return;
		}
		ServerInstance instance = new ServerInstance(url);
		if (servers.remove(instance)) {
			log.info("Deregistered server instance: {}", instance.getUrl());
		}
	}

	/**
	 * Returns a copy of the registered server instances.
	 */
	public List<ServerInstance> getServers() {
		return new ArrayList<>(servers);
	}

	/**
	 * Chooses a healthy server instance based on the active routing algorithm.
	 */
	public ServerInstance chooseServer(HttpServletRequest request) {
		List<ServerInstance> healthy = servers.stream()
				.filter(ServerInstance::isHealthy)
				.toList();

		if (healthy.isEmpty()) {
			return null;
		}

		String algorithm = properties.getAlgorithm();
		if (algorithm == null) {
			algorithm = "round-robin";
		}

		return switch (algorithm.toLowerCase()) {
			case "random" -> chooseRandom(healthy);
			case "sticky-store" -> chooseStickyStore(healthy, request);
			default -> chooseRoundRobin(healthy);
		};
	}

	private ServerInstance chooseRoundRobin(List<ServerInstance> healthy) {
		int index = Math.abs(roundRobinCounter.getAndIncrement()) % healthy.size();
		return healthy.get(index);
	}

	private ServerInstance chooseRandom(List<ServerInstance> healthy) {
		int index = ThreadLocalRandom.current().nextInt(healthy.size());
		return healthy.get(index);
	}

	private ServerInstance chooseStickyStore(List<ServerInstance> healthy, HttpServletRequest request) {
		String storeId = request.getHeader("Store-Id");
		if (storeId == null || storeId.isBlank()) {
			storeId = request.getParameter("storeId");
		}
		if (storeId == null || storeId.isBlank()) {
			// Fallback to client IP
			storeId = request.getRemoteAddr();
		}
		if (storeId == null || storeId.isBlank()) {
			return chooseRoundRobin(healthy);
		}
		int hash = Math.abs(storeId.hashCode());
		int index = hash % healthy.size();
		return healthy.get(index);
	}

	/**
	 * Scheduled job to perform parallel health checks across all registered servers.
	 */
	@Scheduled(fixedRateString = "${loadbalancer.health-check-interval-ms:5000}")
	public void runHealthChecks() {
		if (servers.isEmpty()) {
			return;
		}

		log.debug("Running health checks for {} servers...", servers.size());

		List<CompletableFuture<Void>> futures = servers.stream()
				.map(server -> CompletableFuture.runAsync(() -> checkHealthAndSet(server)))
				.toList();

		CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
	}

	private void checkHealthAndSet(ServerInstance server) {
		boolean isHealthy = checkHealth(server.getUrl());
		if (server.isHealthy() != isHealthy) {
			log.info("Server {} health status changed from {} to {}",
					server.getUrl(), server.isHealthy() ? "HEALTHY" : "UNHEALTHY", isHealthy ? "HEALTHY" : "UNHEALTHY");
		}
		server.setHealthy(isHealthy);
	}

	private boolean checkHealth(String url) {
		try {
			RestClient restClient = restClientBuilder.baseUrl(url).build();
			restClient.get()
					.uri("/health")
					.retrieve()
					.toBodilessEntity();
			return true;
		} catch (Exception e) {
			log.warn("Health check failed for server {}: {}", url, e.getMessage());
			return false;
		}
	}
}
