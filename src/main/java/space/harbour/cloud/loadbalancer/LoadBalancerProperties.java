package space.harbour.cloud.loadbalancer;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Configuration properties for the Redirect Load Balancer.
 */
@Component
@ConfigurationProperties(prefix = "loadbalancer")
public class LoadBalancerProperties {

	private boolean enabled = false;
	private String algorithm = "round-robin";
	private List<String> servers = new ArrayList<>();
	private long healthCheckIntervalMs = 5000;

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public String getAlgorithm() {
		return algorithm;
	}

	public void setAlgorithm(String algorithm) {
		this.algorithm = algorithm;
	}

	public List<String> getServers() {
		return servers;
	}

	public void setServers(List<String> servers) {
		this.servers = servers;
	}

	public long getHealthCheckIntervalMs() {
		return healthCheckIntervalMs;
	}

	public void setHealthCheckIntervalMs(long healthCheckIntervalMs) {
		this.healthCheckIntervalMs = healthCheckIntervalMs;
	}
}
