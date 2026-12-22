package br.com.fluiar.selecao.support;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;

import br.com.fluiar.selecao.model.User;
import br.com.fluiar.selecao.repository.UserRepository;
import br.com.fluiar.selecao.security.AttemptLimiter;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
public abstract class ApiIntegrationTest {

    protected static final String DEFAULT_PASSWORD = "senhaforte1";

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String CLIENT_EMAIL = "cliente@email.com";
    private static final String CLIENT_PHONE = "31999999999";
    private static final int PRODUCT_QUANTITY = 1;
    private static final Pattern EMAIL_TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");
    private static final long MAX_WAIT_SECONDS = 10;

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    protected java.time.Clock testClock;

    @MockitoBean
    protected br.com.fluiar.selecao.service.StoreProductCollector storeCollector;

    @MockitoBean
    protected JavaMailSender mailSender;

    @Autowired
    protected MockMvcTester mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected JsonMapper jsonMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private AttemptLimiter attemptLimiter;

    protected record TestSession(String token, UUID userId, UUID officeId) {
    }

    @BeforeEach
    protected void cleanDatabase() {
        jdbc.execute("TRUNCATE offices CASCADE");
    }

    /** The context is shared by every test, so attempt counts would leak from one test into the next. */
    @BeforeEach
    void clearAttemptLimiter() {
        attemptLimiter.clear();
    }

    protected String json(Object body) {
        return jsonMapper.writeValueAsString(body);
    }

    @Autowired
    private br.com.fluiar.selecao.repository.ProductCategoryRepository categoryRepository;

    @Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    protected TestSession createAdmin(String name, String email) {
        UUID officeId = UUID.randomUUID();
        jdbc.update("insert into offices (id, name, created_at, updated_at) values (?, ?, now(), now())",
                officeId, "Escritório de " + name);
        return insertAccount(officeId, null, "ADMIN", name, email);
    }

    protected TestSession createAdminInOffice(TestSession owner, String name, String email) {
        return insertAccount(owner.officeId(), null, "ADMIN", name, email);
    }

    protected TestSession createClientAccount(TestSession admin, UUID clientId, String email) {
        String name = jdbc.queryForObject("select name from clients where id = ?", String.class, clientId);
        return insertAccount(admin.officeId(), clientId, "CLIENT", name, email);
    }

    private TestSession insertAccount(UUID officeId, UUID clientId, String role, String name, String email) {
        jdbc.update("""
                insert into users (id, office_id, client_id, role, name, email, password_hash, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, now(), now())
                """, UUID.randomUUID(), officeId, clientId, role, name, email, passwordEncoder.encode(DEFAULT_PASSWORD));
        var result = requestLogIn(email, DEFAULT_PASSWORD);
        assertThat(result).hasStatus(HttpStatus.OK);
        return sessionOf(result);
    }

    protected MvcTestResult requestLogIn(String email, String password) {
        return mvc.post().uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email, "password", password)))
                .exchange();
    }

    protected MvcTestResult requestMe(String token) {
        return mvc.get().uri("/api/me").header(HttpHeaders.AUTHORIZATION, bearer(token)).exchange();
    }

    protected MvcTestResult requestProfileUpdate(TestSession session, String name, String email) {
        return putProfile(session, Map.of("name", name, "email", email));
    }

    protected MvcTestResult requestProfileUpdate(
            TestSession session, String name, String email, String currentPassword) {
        Map<String, String> body = new HashMap<>();
        body.put("name", name);
        body.put("email", email);
        body.put("currentPassword", currentPassword);
        return putProfile(session, body);
    }

    protected MvcTestResult requestPasswordChange(TestSession session, String currentPassword, String newPassword) {
        return mvc.put().uri("/api/me/password")
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("currentPassword", currentPassword, "newPassword", newPassword)))
                .exchange();
    }

    protected MvcTestResult requestClientInvitation(TestSession owner, UUID clientId) {
        return mvc.post().uri("/api/clients/{clientId}/invitations", clientId)
                .header(HttpHeaders.AUTHORIZATION, bearer(owner)).exchange();
    }

    protected MvcTestResult requestInvitationAcceptance(String token, String password) {
        return mvc.post().uri("/api/auth/invitations/{token}/acceptance", token)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("password", password))).exchange();
    }

    protected TestSession inviteClient(TestSession owner, UUID clientId) {
        assertThat(requestClientInvitation(owner, clientId)).hasStatus(HttpStatus.CREATED);
        String email = jdbc.queryForObject("select email from clients where id = ?", String.class, clientId);
        var result = requestInvitationAcceptance(extractToken(lastEmailTo(email).getText()), DEFAULT_PASSWORD);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return sessionOf(result);
    }

    /** Creates a client of the session's office through the API and returns its id. */
    protected UUID createClient(TestSession session, String name) {
        return createClient(session, name, CLIENT_EMAIL);
    }

    protected UUID createClient(TestSession session, String name, String email) {
        var result = mvc.post().uri("/api/clients").header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", name, "email", email, "phone", CLIENT_PHONE))).exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return UUID.fromString(readJson(result, "$.id"));
    }

    /** Creates a list for the client through the API and returns its id. */
    protected UUID createList(TestSession session, UUID clientId, String name) {
        var result = mvc.post().uri("/api/lists")
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", name, "clientId", clientId, "members", List.of())))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);

        return UUID.fromString(readJson(result, "$.id"));
    }

    /** Replaces the list's other profiles through the API; the principal profile stays the same. */
    protected void setMembers(TestSession session, UUID listId, UUID principalId, Map<UUID, String> rolesByClient) {
        String name = jdbc.queryForObject("select name from shopping_lists where id = ?", String.class, listId);
        var members = rolesByClient.entrySet().stream()
                .map(entry -> Map.of("clientId", entry.getKey(), "role", entry.getValue())).toList();
        var result = mvc.put().uri("/api/lists/{id}", listId).header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", name, "clientId", principalId, "members", members))).exchange();
        assertThat(result).hasStatus(HttpStatus.OK);
    }

    protected void addMember(TestSession session, UUID listId, UUID principalId, UUID clientId, String role) {
        setMembers(session, listId, principalId, Map.of(clientId, role));
    }

    /** Creates a room at the end of the list through the API and returns its id. */
    protected UUID createRoom(TestSession session, UUID listId, String name) {
        var result = mvc.post().uri("/api/lists/{listId}/rooms", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("name", name)))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);

        return UUID.fromString(readJson(result, "$.id"));
    }

    protected UUID categoryId(TestSession session, br.com.fluiar.selecao.model.CategoryGroup group, String name) {
        return jdbc.queryForObject(
                "select id from product_categories where office_id = ? and category_group = ? and name = ?",
                UUID.class, session.officeId(), group.name(), name);
    }

    protected UUID categoryId(TestSession session, String name) {
        if (br.com.fluiar.selecao.model.ProductCategory.DEFAULT_NAME.equals(name)) {
            return categoryId(session, br.com.fluiar.selecao.model.CategoryGroup.AMBIENTACAO, name);
        }
        return jdbc.queryForObject("select id from product_categories where office_id = ? and name = ?", UUID.class,
                session.officeId(), name);
    }

    protected UUID tagId(TestSession session, String name) {
        return jdbc.queryForObject("select id from product_tags where office_id = ? and name = ?", UUID.class,
                session.officeId(), name);
    }

    protected br.com.fluiar.selecao.model.ProductCategory defaultCategory(UUID officeId) {
        return categoryRepository.findByOfficeIdAndGroupAndNameKey(
                officeId, br.com.fluiar.selecao.model.CategoryGroup.AMBIENTACAO, "outros").orElseThrow();
    }

    /** Creates a product with quantity 1, no price and no links in the room through the API, and returns its id. */
    protected UUID createProduct(TestSession session, UUID listId, UUID roomId, String name) {
        var result = mvc.post().uri("/api/lists/{listId}/products", listId)
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("roomId", roomId, "categoryId", categoryId(session, "Outros"), "name", name,
                        "quantity", PRODUCT_QUANTITY)))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.CREATED);

        return UUID.fromString(readJson(result, "$.id"));
    }

    protected String bearer(TestSession session) {
        return bearer(session.token());
    }

    protected String bearer(String token) {
        return BEARER_PREFIX + token;
    }

    protected String readJson(MvcTestResult result, String jsonPath) {
        String body = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return JsonPath.read(body, jsonPath);
    }

    /** The password reset e-mail is sent after the response, so this waits for it. */
    protected SimpleMailMessage lastEmailTo(String recipient) {
        await().atMost(MAX_WAIT_SECONDS, SECONDS).untilAsserted(() -> assertThat(emailsTo(recipient)).isNotEmpty());
        return emailsTo(recipient).getLast();
    }

    protected List<SimpleMailMessage> emailsTo(String recipient) {
        ArgumentCaptor<SimpleMailMessage> sentEmails = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, atLeast(0)).send(sentEmails.capture());
        ArgumentCaptor<SimpleMailMessage[]> sentBatches = ArgumentCaptor.forClass(SimpleMailMessage[].class);
        verify(mailSender, atLeast(0)).send(sentBatches.capture());

        return Stream.concat(
                        sentEmails.getAllValues().stream(),
                        sentBatches.getAllValues().stream().flatMap(Arrays::stream))
                .filter(email -> List.of(email.getTo()).contains(recipient))
                .toList();
    }

    protected String extractToken(String emailText) {
        Matcher token = EMAIL_TOKEN.matcher(emailText);
        assertThat(token.find()).isTrue();
        return token.group(1);
    }

    protected MvcTestResult requestDuringConcurrentUserChange(
            TestSession session, Consumer<User> change, Callable<MvcTestResult> request) throws Exception {
        return requestsDuringConcurrentUserChange(session, change, List.of(request)).getFirst();
    }

    /** Runs the requests during a concurrent transaction that locks the user's row and changes the user. */
    protected List<MvcTestResult> requestsDuringConcurrentUserChange(
            TestSession session, Consumer<User> change, List<Callable<MvcTestResult>> requests) throws Exception {
        return requestsDuringConcurrentTransaction(
                () -> change.accept(userRepository.findByIdForUpdate(session.userId()).orElseThrow()), requests);
    }

    /**
     * Another transaction runs {@code lockingWork}, which locks rows and may change them, and does not commit yet. It
     * commits only once every request is waiting for a lock or has already finished, so a request that waits has to
     * build on that work instead of overwriting it. Requests that wait together overlap: each one has passed its
     * checks before the lock.
     */
    protected List<MvcTestResult> requestsDuringConcurrentTransaction(
            Runnable lockingWork, List<Callable<MvcTestResult>> requests) throws Exception {
        CompletableFuture<Void> rowsLocked = new CompletableFuture<>();
        CompletableFuture<Void> commitAllowed = new CompletableFuture<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(requests.size() + 1)) {
            Future<?> concurrentChange = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                lockingWork.run();
                rowsLocked.complete(null);
                commitAllowed.orTimeout(MAX_WAIT_SECONDS, SECONDS).join();
            }));
            rowsLocked.get(MAX_WAIT_SECONDS, SECONDS);

            List<Future<MvcTestResult>> responses = requests.stream().map(executor::submit).toList();
            await().atMost(MAX_WAIT_SECONDS, SECONDS)
                    .until(() -> sessionsWaitingForLock() + finishedCount(responses) >= requests.size());
            commitAllowed.complete(null);

            concurrentChange.get(MAX_WAIT_SECONDS, SECONDS);
            List<MvcTestResult> results = new ArrayList<>();
            for (Future<MvcTestResult> response : responses) {
                results.add(response.get(MAX_WAIT_SECONDS, SECONDS));
            }
            return results;
        }
    }

    /**
     * The status of each response. A request that ended in an unhandled exception, which a real server answers with
     * 500, fails the test here.
     */
    protected List<HttpStatus> statusesOf(List<MvcTestResult> results) {
        results.forEach(result -> assertThat(result.getUnresolvedException()).as("unhandled exception").isNull());
        return results.stream().map(result -> HttpStatus.valueOf(result.getResponse().getStatus())).toList();
    }

    protected int storedCredentialsVersion(TestSession session) {
        return jdbc.queryForObject(
                "select credentials_version from users where id = ?", Integer.class, session.userId());
    }

    private MvcTestResult putProfile(TestSession session, Map<String, String> body) {
        return mvc.put().uri("/api/me")
                .header(HttpHeaders.AUTHORIZATION, bearer(session))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body))
                .exchange();
    }

    private TestSession sessionOf(MvcTestResult authResponse) {
        return new TestSession(
                readJson(authResponse, "$.accessToken"),
                UUID.fromString(readJson(authResponse, "$.user.id")),
                UUID.fromString(readJson(authResponse, "$.user.officeId")));
    }

    private int sessionsWaitingForLock() {
        return jdbc.queryForObject(
                "select count(*) from pg_stat_activity where wait_event_type = 'Lock'", Integer.class);
    }

    private static int finishedCount(List<Future<MvcTestResult>> responses) {
        return (int) responses.stream().filter(Future::isDone).count();
    }
}
