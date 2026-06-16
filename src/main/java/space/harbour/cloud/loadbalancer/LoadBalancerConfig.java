package space.harbour.cloud.loadbalancer;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Configuration class that activates scheduling and runs the initial health check
 * when the application is fully started.
 */
@Configuration
@EnableScheduling
public class LoadBalancerConfig implements ApplicationListener<ApplicationReadyEvent> {

	private final LoadBalancerService loadBalancerService;

	public LoadBalancerConfig(LoadBalancerService loadBalancerService) {
		this.loadBalancerService = loadBalancerService;
	}

	@Override
	public void onApplicationEvent(ApplicationReadyEvent event) {
		// Trigger the initial health check once the application is ready
		loadBalancerService.runHealthChecks();
	}
}
