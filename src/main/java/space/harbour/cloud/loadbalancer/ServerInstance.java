package space.harbour.cloud.loadbalancer;

import java.util.Objects;

/**
 * Represents a registered backend application server instance.
 */
public class ServerInstance {

	private final String url;
	private volatile boolean healthy;

	public ServerInstance(String url) {
		this.url = normalizeUrl(url);
		this.healthy = false; // Initially unhealthy until first check passes
	}

	public ServerInstance(String url, boolean healthy) {
		this.url = normalizeUrl(url);
		this.healthy = healthy;
	}

	public String getUrl() {
		return url;
	}

	public boolean isHealthy() {
		return healthy;
	}

	public void setHealthy(boolean healthy) {
		this.healthy = healthy;
	}

	private String normalizeUrl(String url) {
		if (url == null) {
			return "";
		}
		String trimmed = url.trim();
		if (trimmed.endsWith("/")) {
			return trimmed.substring(0, trimmed.length() - 1);
		}
		return trimmed;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) return true;
		if (o == null || getClass() != o.getClass()) return false;
		ServerInstance that = (ServerInstance) o;
		return Objects.equals(url, that.url);
	}

	@Override
	public int hashCode() {
		return Objects.hash(url);
	}

	@Override
	public String toString() {
		return "ServerInstance{" +
				"url='" + url + '\'' +
				", healthy=" + healthy +
				'}';
	}
}
