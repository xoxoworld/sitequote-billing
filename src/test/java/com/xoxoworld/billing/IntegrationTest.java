package com.xoxoworld.billing;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/** Base for tests against the running app and a real Postgres 17 (Testcontainers). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = "billing.hmac-secret=" + IntegrationTest.TEST_SECRET)
public abstract class IntegrationTest {

	public static final String TEST_SECRET = "test-secret-test-secret-test-secret-0123";

	@Autowired
	protected JdbcTemplate jdbc;

	@LocalServerPort
	protected int port;

}
