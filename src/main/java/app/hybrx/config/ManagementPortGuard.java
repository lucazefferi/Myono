package app.hybrx.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PostConstruct;

/**
 * Refuses to start when the actuator would be reachable on the public port.
 *
 * <p>The management chain in {@link SecurityConfig} permits every actuator endpoint, and it is
 * safe because it applies only to requests that arrived on {@code management.server.port} — a
 * port the proxy never publishes. The whole of that safety was one environment variable:
 * {@code MANAGEMENT_SERVER_PORT=${PORT}} is the obvious shortcut when a platform wants its health
 * check on the public port, and taking it made {@code /actuator/health}, {@code /metrics} and
 * {@code /prometheus} public and unauthenticated with nothing going red. {@code OPERAZIONI.md}
 * forbade it in words. Security audit of September 2026, M-13: a security rule that lives in a
 * sentence gets a mechanism.
 *
 * <p>Fails closed at start-up, which is the one moment a wrong variable is cheap to fix. What it
 * checks: the management port is set, and it is not the application port. The exposure list is
 * checked by {@code ManagementPortGuardTest} against the properties file, because a wildcard
 * there is a fact about the configuration and not about a running instance.
 */
@Configuration
public class ManagementPortGuard {

    private final int serverPort;
    private final int managementPort;

    public ManagementPortGuard(
            @Value("${server.port:8080}") int serverPort,
            @Value("${management.server.port:-1}") int managementPort) {
        this.serverPort = serverPort;
        this.managementPort = managementPort;
    }

    @PostConstruct
    void refuseToShareThePublicPort() {
        check(serverPort, managementPort);
    }

    /** The rule, reachable without a context. */
    static void check(int serverPort, int managementPort) {
        if (managementPort <= 0) {
            throw new IllegalStateException(
                    "management.server.port must be set: without it the actuator chain applies to "
                            + "nothing, and with it on the public port the actuator is public");
        }
        if (managementPort == serverPort) {
            throw new IllegalStateException(
                    "management.server.port (" + managementPort + ") equals server.port: the actuator "
                            + "would be public and unauthenticated. Do not move it onto the "
                            + "application port to satisfy a health check - see OPERAZIONI.md 6.4");
        }
    }
}
