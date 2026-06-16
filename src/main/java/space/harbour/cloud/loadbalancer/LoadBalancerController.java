package space.harbour.cloud.loadbalancer;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Controller providing admin REST endpoints to dynamically register,
 * deregister, and monitor backend instances in the load balancer pool.
 */
@RestController
@RequestMapping("/api/v1/loadbalancer")
public class LoadBalancerController {

	private final LoadBalancerService loadBalancerService;

	public LoadBalancerController(LoadBalancerService loadBalancerService) {
		this.loadBalancerService = loadBalancerService;
	}

	/**
	 * Dynamically registers a backend server url.
	 */
	@PostMapping("/register")
	public ResponseEntity<Map<String, String>> register(@RequestParam("url") String url) {
		if (url == null || url.isBlank()) {
			return ResponseEntity.badRequest().body(Map.of("error", "URL parameter is required"));
		}
		loadBalancerService.registerServer(url);
		return ResponseEntity.ok(Map.of("status", "registered", "url", url));
	}

	/**
	 * Dynamically deregisters a backend server url.
	 */
	@PostMapping("/deregister")
	public ResponseEntity<Map<String, String>> deregister(@RequestParam("url") String url) {
		if (url == null || url.isBlank()) {
			return ResponseEntity.badRequest().body(Map.of("error", "URL parameter is required"));
		}
		loadBalancerService.deregisterServer(url);
		return ResponseEntity.ok(Map.of("status", "deregistered", "url", url));
	}

	/**
	 * Lists all registered servers and their health status.
	 */
	@GetMapping("/servers")
	public List<ServerInstance> getServers() {
		return loadBalancerService.getServers();
	}
}
