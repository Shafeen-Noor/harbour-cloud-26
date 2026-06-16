package space.harbour.cloud.loadbalancer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
		"loadbalancer.enabled=true",
		"loadbalancer.servers=http://localhost:8081,http://localhost:8082",
		"loadbalancer.algorithm=round-robin",
		"loadbalancer.health-check-interval-ms=999999" // Prevent background schedules from running during tests
})
class LoadBalancerTest {

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private LoadBalancerProperties properties;

	@Autowired
	private LoadBalancerService loadBalancerService;

	@Autowired
	private RestClient.Builder restClientBuilder;

	@Autowired
	private LoadBalancerFilter loadBalancerFilter;

	private MockRestServiceServer mockRestServer;

	@BeforeEach
	void setUp() {
		mockRestServer = MockRestServiceServer.bindTo(restClientBuilder).build();
		// Clear/reset servers to known state before each test
		loadBalancerService.getServers().forEach(s -> loadBalancerService.deregisterServer(s.getUrl()));
		loadBalancerService.registerServer("http://localhost:8081");
		loadBalancerService.registerServer("http://localhost:8082");
	}

	private MockMvc mockMvc() {
		return MockMvcBuilders.webAppContextSetup(context)
				.addFilters(loadBalancerFilter)
				.build();
	}

	@Test
	void healthEndpointReturnsUp() throws Exception {
		mockMvc().perform(get("/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));
	}

	@Test
	void registersAndDeregistersServersDynamically() throws Exception {
		MockMvc mvc = mockMvc();

		// Current servers (from setup): http://localhost:8081, http://localhost:8082
		mvc.perform(get("/api/v1/loadbalancer/servers"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(2)));

		// Register http://localhost:8083
		mvc.perform(post("/api/v1/loadbalancer/register")
						.param("url", "http://localhost:8083"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("registered"))
				.andExpect(jsonPath("$.url").value("http://localhost:8083"));

		mvc.perform(get("/api/v1/loadbalancer/servers"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(3)));

		// Deregister http://localhost:8083
		mvc.perform(post("/api/v1/loadbalancer/deregister")
						.param("url", "http://localhost:8083"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("deregistered"));

		mvc.perform(get("/api/v1/loadbalancer/servers"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(2)));
	}

	@Test
	void performsHealthChecksSuccessfully() {
		// Mock health check endpoints for 8081 (healthy) and 8082 (unhealthy)
		mockRestServer.expect(ExpectedCount.once(), requestTo("http://localhost:8081/health"))
				.andExpect(method(HttpMethod.GET))
				.andRespond(withSuccess("{\"status\":\"UP\"}", MediaType.APPLICATION_JSON));

		mockRestServer.expect(ExpectedCount.once(), requestTo("http://localhost:8082/health"))
				.andExpect(method(HttpMethod.GET))
				.andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

		// Run health checks
		loadBalancerService.runHealthChecks();

		// Verify statuses
		List<ServerInstance> instances = loadBalancerService.getServers();
		ServerInstance s8081 = instances.stream().filter(s -> s.getUrl().equals("http://localhost:8081")).findFirst().orElseThrow();
		ServerInstance s8082 = instances.stream().filter(s -> s.getUrl().equals("http://localhost:8082")).findFirst().orElseThrow();

		assertTrue(s8081.isHealthy());
		assertFalse(s8082.isHealthy());

		mockRestServer.verify();
	}

	@Test
	void redirectsRequestsRoundRobin() throws Exception {
		// Set both servers to healthy
		loadBalancerService.getServers().forEach(s -> s.setHealthy(true));
		properties.setAlgorithm("round-robin");

		MockMvc mvc = mockMvc();

		// Request 1: should redirect to one of them
		String loc1 = mvc.perform(get("/api/v1/payments")
						.param("storeId", "store-1"))
				.andExpect(status().isFound()) // 302 Found
				.andReturn().getResponse().getHeader("Location");

		// Request 2: should redirect to the other
		String loc2 = mvc.perform(get("/api/v1/payments")
						.param("storeId", "store-1"))
				.andExpect(status().isFound())
				.andReturn().getResponse().getHeader("Location");

		assertNotNull(loc1);
		assertNotNull(loc2);
		assertNotEquals(loc1, loc2);
		assertTrue(loc1.contains("8081") || loc1.contains("8082"));
		assertTrue(loc2.contains("8081") || loc2.contains("8082"));
	}

	@Test
	void redirectsStickyStoreToSameServer() throws Exception {
		// Set both servers to healthy
		loadBalancerService.getServers().forEach(s -> s.setHealthy(true));
		properties.setAlgorithm("sticky-store");

		MockMvc mvc = mockMvc();

		// Requests for "store-a" should always go to the same server
		String locA1 = mvc.perform(get("/api/v1/payments")
						.header("Store-Id", "store-a"))
				.andExpect(status().isFound())
				.andReturn().getResponse().getHeader("Location");

		String locA2 = mvc.perform(get("/api/v1/payments")
						.header("Store-Id", "store-a"))
				.andExpect(status().isFound())
				.andReturn().getResponse().getHeader("Location");

		assertEquals(locA1, locA2);

		// Requests for "store-b" might go to the same or other, but let's check it's consistent
		String locB1 = mvc.perform(get("/api/v1/payments")
						.header("Store-Id", "store-b"))
				.andExpect(status().isFound())
				.andReturn().getResponse().getHeader("Location");

		String locB2 = mvc.perform(get("/api/v1/payments")
						.header("Store-Id", "store-b"))
				.andExpect(status().isFound())
				.andReturn().getResponse().getHeader("Location");

		assertEquals(locB1, locB2);
	}

	@Test
	void returns503WhenNoHealthyServers() throws Exception {
		// Set both servers to unhealthy
		loadBalancerService.getServers().forEach(s -> s.setHealthy(false));

		mockMvc().perform(get("/api/v1/payments")
						.param("storeId", "store-1"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.title").value("Service Unavailable"))
				.andExpect(jsonPath("$.status").value(503));
	}
}
