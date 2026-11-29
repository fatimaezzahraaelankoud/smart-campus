package ma.smartcampus.auth.it;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class AuthFlowIT {

    private static final String ADMIN_EMAIL = "admin@campus.local";
    private static final String PASSWORD = "Str0ng!Passw0rd#";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.admin.initial-password", () -> PASSWORD);
    }

    @LocalServerPort
    int port;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
    }

    @Test
    void loginRefreshRotationAndReplayDetection() {
        Map<String, Object> login = login(ADMIN_EMAIL, PASSWORD);
        String firstRefresh = (String) login.get("refreshToken");

        Map<String, Object> refreshed = given().contentType(ContentType.JSON)
                .body(Map.of("refreshToken", firstRefresh))
                .post("/api/v1/auth/refresh")
                .then().statusCode(200)
                .body("accessToken", notNullValue())
                .extract().path("$");
        String secondRefresh = (String) refreshed.get("refreshToken");

        // rejouer le premier jeton : 401 et toute la famille est révoquée
        given().contentType(ContentType.JSON).body(Map.of("refreshToken", firstRefresh))
                .post("/api/v1/auth/refresh").then().statusCode(401);
        given().contentType(ContentType.JSON).body(Map.of("refreshToken", secondRefresh))
                .post("/api/v1/auth/refresh").then().statusCode(401);
    }

    @Test
    void studentCannotListUsersAndTamperedTokenIsRejected() {
        String email = "etu-" + UUID.randomUUID() + "@campus.local";
        createUser(email, "ETUDIANT");

        String studentToken = (String) login(email, PASSWORD).get("accessToken");
        given().auth().oauth2(studentToken).get("/api/v1/users").then().statusCode(403);

        String tampered = studentToken.substring(0, studentToken.length() - 4) + "AAAA";
        given().auth().oauth2(tampered).get("/api/v1/auth/me").then().statusCode(401);
    }

    @Test
    void accountIsLockedAfterFiveFailures() {
        String email = "lock-" + UUID.randomUUID() + "@campus.local";
        createUser(email, "ETUDIANT");

        for (int i = 0; i < 5; i++) {
            given().contentType(ContentType.JSON)
                    .body(Map.of("email", email, "password", "Wrong!Passw0rd#"))
                    .post("/api/v1/auth/login").then().statusCode(401);
        }
        given().contentType(ContentType.JSON)
                .body(Map.of("email", email, "password", PASSWORD))
                .post("/api/v1/auth/login").then().statusCode(403).body("code", equalTo("ACCOUNT_LOCKED"));
    }

    @Test
    void jwksIsPublicAndNeverContainsPrivateKey() {
        given().get("/api/v1/auth/.well-known/jwks.json")
                .then().statusCode(200)
                .body("keys", hasSize(1))
                .body("keys[0].kid", notNullValue())
                .body("keys[0].d", equalTo(null))
                .body("keys[0].n", not(equalTo(null)));
    }

    // ---------- helpers ----------

    private Map<String, Object> login(String email, String password) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("email", email, "password", password))
                .post("/api/v1/auth/login")
                .then().statusCode(200)
                .extract().path("$");
    }

    private void createUser(String email, String role) {
        String adminToken = (String) login(ADMIN_EMAIL, PASSWORD).get("accessToken");
        given().auth().oauth2(adminToken).contentType(ContentType.JSON)
                .body(Map.of("email", email, "role", role, "temporaryPassword", PASSWORD))
                .post("/api/v1/users")
                .then().statusCode(201);
    }
}
