package app.integration;

import app.domain.AppointmentStatus;
import app.domain.Pet;
import app.domain.PetType;
import app.repository.AppointmentRepository;
import app.repository.PetRepository;
import app.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Security & Concurrency Integration Tests")
class SecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AppointmentRepository appointmentRepository;

    @Autowired
    private PetRepository petRepository;

    @Autowired
    private UserRepository userRepository;

    @BeforeEach
    void cleanUp() {
        appointmentRepository.deleteAll();
        petRepository.deleteAll();
        userRepository.findAll().stream()
                .filter(u -> !"admin".equals(u.getUsername()))
                .forEach(userRepository::delete);
    }

    @Test
    @DisplayName("Unauthenticated requests to protected endpoints should return 401")
    void shouldRejectUnauthenticatedRequests() throws Exception {
        mockMvc.perform(get("/ping"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/pets"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required"));

        mockMvc.perform(get("/appointments"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Registration should create USER and reject duplicate usernames")
    void shouldRegisterUserAndRejectDuplicates() throws Exception {
        String body = "{\"username\":\"alice\",\"password\":\"secret123\"}";

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.role").value("USER"));

        mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Users should only access their own pets and appointments while data remains unchanged on denial")
    void shouldIsolateUserResourcesAndKeepDataUnchangedOnForbidden() throws Exception {
        registerUser("alice", "pass123");
        registerUser("bob", "pass123");

        String alicePetId = createPetAs("alice", "pass123", "Barsik", PetType.CAT, "Alice", true);
        String futureTime = LocalDateTime.now().plusDays(3).withHour(10).withMinute(0).withSecond(0).withNano(0).toString();
        String apptBody = String.format("{\"petId\":\"%s\",\"vetName\":\"Dr. House\",\"dateTime\":\"%s\",\"durationMinutes\":30}", alicePetId, futureTime);

        MvcResult apptRes = mockMvc.perform(post("/appointments")
                        .with(httpBasic("alice", "pass123"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(apptBody))
                .andExpect(status().isCreated())
                .andReturn();
        String apptId = objectMapper.readTree(apptRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(get("/pets").with(httpBasic("bob", "pass123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(get("/pets/" + alicePetId).with(httpBasic("bob", "pass123")))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/pets/" + alicePetId)
                        .with(httpBasic("bob", "pass123"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hacked\",\"type\":\"CAT\",\"ownerName\":\"Bob\",\"vaccinated\":false}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/pets/" + alicePetId).with(httpBasic("bob", "pass123")))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/appointments")
                        .with(httpBasic("bob", "pass123"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(apptBody))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/appointments/" + apptId).with(httpBasic("bob", "pass123")))
                .andExpect(status().isForbidden());

        Pet persisted = petRepository.findById(java.util.UUID.fromString(alicePetId)).orElseThrow();
        assertEquals("Barsik", persisted.getName());
        assertEquals(1, appointmentRepository.count());
    }

    @Test
    @DisplayName("Admin operations should be forbidden for USER and allowed for ADMIN")
    void shouldEnforceAdminOnlyOperations() throws Exception {
        String aliceId = registerUser("alice", "pass123");
        String petId = createPetAs("alice", "pass123", "Rex", PetType.DOG, "Alice", true);
        String futureTime = LocalDateTime.now().plusDays(2).withHour(14).withMinute(0).withSecond(0).withNano(0).toString();
        String apptBody = String.format("{\"petId\":\"%s\",\"vetName\":\"Dr. Watson\",\"dateTime\":\"%s\",\"durationMinutes\":30}", petId, futureTime);

        MvcResult apptRes = mockMvc.perform(post("/appointments")
                        .with(httpBasic("alice", "pass123"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(apptBody))
                .andExpect(status().isCreated())
                .andReturn();
        String apptId = objectMapper.readTree(apptRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/appointments/" + apptId + "/complete").with(httpBasic("alice", "pass123")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/admin/users").with(httpBasic("alice", "pass123")))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/admin/users/" + aliceId + "/role")
                        .with(httpBasic("alice", "pass123"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());

        assertEquals(AppointmentStatus.SCHEDULED,
                appointmentRepository.findById(java.util.UUID.fromString(apptId)).orElseThrow().getStatus());

        mockMvc.perform(post("/appointments/" + apptId + "/complete").with(httpBasic("admin", "admin123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(get("/admin/users").with(httpBasic("admin", "admin123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(patch("/admin/users/" + aliceId + "/role")
                        .with(httpBasic("admin", "admin123"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    @DisplayName("Concurrent requests from multiple users should isolate data correctly")
    void shouldHandleConcurrentMultiUserRequests() throws Exception {
        int usersCount = 4;
        ExecutorService executor = Executors.newFixedThreadPool(usersCount);
        CountDownLatch ready = new CountDownLatch(usersCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<String>> tasks = new ArrayList<>();

        for (int i = 1; i <= usersCount; i++) {
            final int idx = i;
            tasks.add(() -> {
                String username = "concurrent_user_" + idx;
                String password = "pass_" + idx;
                ready.countDown();
                start.await();

                registerUser(username, password);
                String petId = createPetAs(username, password, "Pet_" + idx, PetType.CAT, username, true);

                MvcResult listRes = mockMvc.perform(get("/pets").with(httpBasic(username, password)))
                        .andExpect(status().isOk())
                        .andReturn();
                JsonNode array = objectMapper.readTree(listRes.getResponse().getContentAsString());
                assertEquals(1, array.size());
                assertEquals(petId, array.get(0).get("id").asText());
                return petId;
            });
        }

        List<Future<String>> futures = new ArrayList<>();
        for (Callable<String> task : tasks) {
            futures.add(executor.submit(task));
        }

        ready.await();
        start.countDown();

        for (Future<String> future : futures) {
            assertNotNull(future.get());
        }
        executor.shutdown();

        assertEquals(usersCount, petRepository.count());
    }

    private String registerUser(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"username\":\"%s\",\"password\":\"%s\"}", username, password)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private String createPetAs(String username, String password, String name, PetType type, String ownerName, boolean vaccinated) throws Exception {
        MvcResult result = mockMvc.perform(post("/pets")
                        .with(httpBasic(username, password))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"name\":\"%s\",\"type\":\"%s\",\"ownerName\":\"%s\",\"vaccinated\":%s}",
                                name, type.name(), ownerName, vaccinated)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }
}
